// Single source for the native Bruno requests and the Postman v2.1 export.
// Run with node generate.mjs [--check]. No npm dependencies.
import { readFileSync, readdirSync, writeFileSync, mkdirSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import assert from 'node:assert/strict';
process.chdir(fileURLToPath(new URL('.', import.meta.url)));

const variables = {
  public_url: 'https://collection-service:8443',
  direct_url: 'https://collection-service:8443',
  player_a_token: '', player_b_token: '', starter_token: '', service_token: '', receipt_token: '',
  player_id: '', grant_id: '', encounter_id: '', result_seq: '1',
  result_digest: 'a'.repeat(64),
  policy_digest: '4d70d8e1170ff9ea387e28a5bbaff52a437f39ff863455e2f641da72f22e6515',
  starter_policy_digest: '74b5c2155886f520e9dd24b5ae1dba9681386d521d46425f961a0ebfc5d7c586'
};
const A = 'player_a_token', B = 'player_b_token', E = 'service_token';
const species = '/api/v1/species', monsters = '/api/v1/collection', teams = '/api/v1/teams';
const team = teams + '/{{team_id}}', monster = monsters + '/{{monster_id}}';
const starter = '/internal/v1/players/{{player_id}}/starter-grant';
const grant = '/internal/players/{{player_id}}/monsters/grant';
const current = '/internal/players/{{player_id}}/teams/{{team_id}}/snapshot';
const freeze = '/internal/v1/team-snapshots', capture = '/internal/v1/encounter-captures/{{encounter_id}}';
const moss = '10000000-0000-4000-8000-000000000001';
const absent = '00000000-0000-4000-8000-000000000000';
const cases = [];
function request(name, method, path, token, status, check, body, save = {}) {
  const internal = path.startsWith('/internal/');
  if (internal) assert(token);
  else assert([null, 'invalid', A, B].includes(token), 'Never send service credentials to the gateway');
  cases.push({name, method, path, token, status, check, body, save, internal});
}
function reject(name, method, path, token, status, code, body) {
  request(name, method, path, token, status,
    "b.code === '" + code + "' && typeof b.retryable === 'boolean' && !!b.correlationId && !b.trace && !b.exception", body);
}

request('Health', 'GET', '/api/v1/health', null, 200, "b.status === 'UP'");
reject('Health malformed bearer', 'GET', '/api/v1/health', 'invalid', 401, 'UNAUTHENTICATED');
request('First catalogue page', 'GET', species + '?limit=2', A, 200,
  "b.items.length === 2 && b.items[0].name === 'Mossgrum' && !!b.nextCursor", undefined, { cursor: 'b.nextCursor' });
request('Next catalogue page', 'GET', species + '?limit=2&cursor={{cursor}}', A, 200,
  "b.items.length === 2 && b.items[0].name === 'Glimmoth'");
reject('Zero page size', 'GET', species + '?limit=0', A, 400, 'INVALID_REQUEST');
request('Species detail', 'GET', species + '/' + moss, A, 200,
  "b.speciesId === '" + moss + "' && b.baseAttributes.force === 6 && b.trait.kind === 'STEADFAST'");
reject('Unknown species', 'GET', species + '/' + absent, A, 404, 'RESOURCE_NOT_FOUND');
request('Species SVG', 'GET', species + '/' + moss + '/image', A, 200,
  "String(b).includes('<svg') && contentType.includes('image/svg+xml')");
reject('Unknown image', 'GET', species + '/' + absent + '/image', A, 404, 'RESOURCE_NOT_FOUND');

const onboarding = {grantId: '{{grant_id}}', rulesVersion: 'v1.0', starterPolicyDigest: '{{starter_policy_digest}}'};
reject('Browser cannot provision', 'PUT', starter, A, 403, 'FORBIDDEN', onboarding);
request('Grant starters', 'PUT', starter, 'starter_token', 201,
  "b.playerId === env('player_id') && b.grantId === env('grant_id') && b.starters.length === 3 && b.starters.every(x => x.initialBond === 1)",
  onboarding, { starter_receipt: 'JSON.stringify(b)' });
request('Replay starter receipt', 'PUT', starter, 'starter_token', 200,
  "JSON.stringify(b) === get('starter_receipt')", onboarding);
reject('Unexpected starter field', 'PUT', starter, 'starter_token', 400, 'INVALID_REQUEST', {...onboarding, bond: 5});
reject('Missing browser credentials', 'GET', monsters, null, 401, 'UNAUTHENTICATED');
request('List A monsters', 'GET', monsters, A, 200,
  "b.items.length === 3 && b.items.every(x => !!x.monsterId && x.bond === 1) && new Set(b.items.map(x => x.monsterId)).size === 3",
  undefined, {monster_id: 'b.items[0].monsterId', second_id: 'b.items[1].monsterId'});
request('B cannot list A monsters', 'GET', monsters, B, 200,
  "Array.isArray(b.items) && !b.items.some(x => x.monsterId === get('monster_id'))");
request('Read A monster', 'GET', monster, A, 200, "b.monsterId === get('monster_id') && !!b.species.speciesId && b.nickname == null");
reject('B cannot read A monster', 'GET', monster, B, 404, 'RESOURCE_NOT_FOUND');
request('Rename A monster', 'PATCH', monster, A, 200, "b.nickname === 'Fern' && b.bond === 1", {nickname: '  Fern  '});
reject('B cannot rename A monster', 'PATCH', monster, B, 404, 'RESOURCE_NOT_FOUND', {nickname:'Taken'});
reject('Reject direct Bond update', 'PATCH', monster, A, 400, 'INVALID_REQUEST', {nickname:'Taken',bond:5});
request('Rejected patches left state intact', 'GET', monster, A, 200, "b.nickname === 'Fern' && b.bond === 1");
request('Clear nickname', 'PATCH', monster, A, 200, "b.monsterId === get('monster_id') && b.nickname == null", {nickname:null});

const members = ['{{monster_id}}','{{second_id}}'];
const create = {name:'Bruno A', monsterIds:members};
reject('Reject duplicate member', 'POST', teams, A, 400, 'INVALID_REQUEST', {...create,monsterIds:[members[0],members[0]]});
reject('B cannot use A monsters', 'POST', teams, B, 403, 'FORBIDDEN', create);
request('Save team', 'POST', teams, A, 201,
  "!!b.teamId && b.valid && b.name === 'Bruno A' && b.monsterIds[0] === get('monster_id') && b.monsterIds[1] === get('second_id')",
  create, {team_id:'b.teamId', first_version:'String(b.teamVersion)'});
reject('Duplicate team name', 'POST', teams, A, 409, 'KEY_CONFLICT', {...create,name:'bruno a'});
request('List A teams', 'GET', teams, A, 200, "b.items.some(x => x.teamId === get('team_id'))");
reject('List teams without credentials', 'GET', teams, null, 401, 'UNAUTHENTICATED');
request('B cannot list A team', 'GET', teams, B, 200, "!b.items.some(x => x.teamId === get('team_id'))");
request('Read saved team', 'GET', team, A, 200, "b.teamId === get('team_id') && b.name === 'Bruno A'");
reject('B cannot read A team', 'GET', team, B, 404, 'RESOURCE_NOT_FOUND');
reject('B cannot rename A team', 'PUT', team, B, 404, 'RESOURCE_NOT_FOUND', {name:'Taken'});
reject('B cannot delete A team', 'DELETE', team, B, 404, 'RESOURCE_NOT_FOUND');
request('Reorder members', 'PUT', team, A, 200,
  "b.name === 'Bruno A' && b.valid && b.monsterIds[0] === get('second_id') && b.teamVersion > Number(get('first_version'))",
  {monsterIds:[...members].reverse()}, {version:'String(b.teamVersion)'});

const ordered = "b.teamId === get('team_id') && b.playerId === env('player_id') && String(b.teamVersion) === get('version') && b.members.length === 2 && b.members[0].monsterId === get('second_id') && b.members[1].monsterId === get('monster_id') && b.members[0].bond === 1";
request('Current snapshot', 'GET', current, E, 200, ordered);
reject('Browser cannot read snapshot', 'GET', current, A, 403, 'FORBIDDEN');
const admission = {playerId:'{{player_id}}',teamId:'{{team_id}}',encounterId:'{{encounter_id}}',expectedTeamVersion:'{{version}}',rulesVersion:'v1.0'};
reject('Stale admission', 'POST', freeze, E, 409, 'KEY_CONFLICT', {...admission,expectedTeamVersion:'{{first_version}}'});
request('Freeze ordered members', 'POST', freeze, E, 201,
  ordered + " && !!b.snapshotId && b.encounterId === env('encounter_id')", admission, {snapshot:'JSON.stringify(b)'});
const reward = {speciesId:'10000000-0000-4000-8000-000000000004',idempotencyKey:'legacy-{{encounter_id}}'};
reject('Unknown reward species', 'POST', grant, E, 404, 'RESOURCE_NOT_FOUND', {...reward,speciesId:absent});
request('Grant Dunekit', 'POST', grant, E, 201,
  "b.playerId === env('player_id') && b.speciesId === '" + reward.speciesId + "' && !!b.monsterId", reward, {reward_id:'b.monsterId'});
request('Replay Dunekit', 'POST', grant, E, 200, "b.monsterId === get('reward_id')", reward);
const result = {playerId:'{{player_id}}',encounterId:'{{encounter_id}}',resultSeq:'{{result_seq}}',resultDigest:'{{result_digest}}',
  rulesVersion:'v1.0',policyDigest:'{{policy_digest}}',outcome:'ACCORD',tier:1,speciesId:moss};
reject('Receipt before settlement', 'GET', capture, 'receipt_token', 404, 'RESOURCE_NOT_FOUND');
reject('Browser cannot settle', 'PUT', capture, A, 403, 'FORBIDDEN', result);
reject('Reject client supplied Bond', 'PUT', capture, E, 400, 'INVALID_REQUEST', {...result,bondAfter:5});
request('Settle duplicate capture', 'PUT', capture, E, 201,
  "b.encounterId === env('encounter_id') && b.playerId === env('player_id') && b.decision === 'DUPLICATE_BOND_INCREASE' && b.bondBefore === 1 && b.bondAfter === 2 && b.bonusEntitlement.standingAmount === '0' && !!b.receiptId",
  result, {receipt:'JSON.stringify(b)'});
request('Replay capture', 'PUT', capture, E, 200, "JSON.stringify(b) === get('receipt')", result);
reject('Conflicting replay', 'PUT', capture, E, 409, 'KEY_CONFLICT', {...result,outcome:'TRUCE'});
reject('Browser cannot read receipt', 'GET', capture, A, 403, 'FORBIDDEN');
request('Player verifies receipt', 'GET', capture, 'receipt_token', 200, "JSON.stringify(b) === get('receipt')");
request('Exactly one Bond increase', 'GET', monsters, A, 200,
  "b.items.length === 4 && b.items.find(x => x.species.name === 'Mossgrum').bond === 2");
request('Delete A team', 'DELETE', team, A, 204, "b == null || String(b).length === 0");
reject('Deleted team missing', 'GET', team, A, 404, 'RESOURCE_NOT_FOUND');
request('Frozen retry after deletion', 'POST', freeze, E, 200, "JSON.stringify(b) === get('snapshot')", admission);

reject('Anonymous catalogue', 'GET', species + '?limit=1', null, 401, 'UNAUTHENTICATED');
reject('Malformed species ID', 'GET', species + '/not-a-uuid', A, 400, 'INVALID_REQUEST');
reject('Malformed image ID', 'GET', species + '/not-a-uuid/image', A, 400, 'INVALID_REQUEST');
reject('Malformed team token', 'GET', teams, 'invalid', 401, 'UNAUTHENTICATED');
reject('Browser cannot grant rewards', 'POST', grant, A, 403, 'FORBIDDEN', reward);
reject('Browser cannot freeze teams', 'POST', freeze, A, 403, 'FORBIDDEN', admission);

// Guard against drift when a route is added or an error case is accidentally removed.
const spec = readFileSync('../../openapi/collection-service.yaml', 'utf8');
const operations = new Map();
let route;
for (const line of spec.split(/\r?\n/)) {
  if (line === 'components:') break;
  if (/^  \//.test(line)) route = line.trim().slice(0, -1);
  const method = line.match(/^    (get|post|patch|put|delete):/);
  if (method) operations.set(method[1].toUpperCase() + ' ' + route, new Set());
}
for (const {method,path,status,check} of cases) {
  const target = method + ' ' + path.split('?')[0];
  const operation = [...operations.keys()].find(op =>
    new RegExp('^' + op.replace(/\{[^}]+\}/g, '[^/]+') + '$').test(target));
  assert(operation, target);
  assert(check && (status >= 400 || (status >= 200 && status < 300)));
  operations.get(operation).add(status >= 400 ? 'error' : 'success');
}
for (const [operation, coverage] of operations) assert.equal(coverage.size, 2, operation);

const files = new Map();
const json = obj => JSON.stringify(obj, null, 2);
const indent = text => text.split('\n').map(line => '  ' + line).join('\n');
const block = (name, value) => name + ' {\n' + indent(value) + '\n}';
const bruno = 'bruno/';
files.set(bruno + 'bruno.json', json({version:'1',name:'Collection Service',type:'collection',ignore:['node_modules','.git']}));
files.set(bruno + 'environments/example.bru', block('vars', Object.entries(variables).map(([k,v]) => k + ':' + (v ? ' ' + v : '')).join('\n')));
const postman = {
  info: {name:'Collection Service',schema:'https://schema.getpostman.com/json/collection/v2.1.0/collection.json'},
  variable: Object.entries(variables).map(([key,value]) => ({key,value,type:'string'})), item:[]
};
function tests(c, bru) {
  const {name,path,status,check,save} = c;
  const lines = [(bru ? 'test' : 'pm.test') + "('" + name + "', function () {",
    ...(bru ? [] : ['  const expect = pm.expect;']),
    '  expect(' + (bru ? 'res.getStatus()' : 'pm.response.code') + ').to.equal(' + status + ');'];
  if (check.includes('env(')) lines.push('  const env = key => ' + (bru ? 'bru.getEnvVar(key)' : 'pm.variables.get(key)') + ';');
  if (check.includes('get(')) lines.push('  const get = key => ' + (bru ? 'bru.getVar(key)' : 'pm.variables.get(key)') + ';');
  const svg = path.endsWith('/image') && status === 200;
  if (svg) lines.push('  const contentType = ' + (bru ? "res.getHeader('content-type')" : "pm.response.headers.get('Content-Type')") + ';');
  const body = bru ? 'res.getBody()' : (svg || status === 204 ? 'pm.response.text()' : 'pm.response.json()');
  lines.push('  const b = ' + body + ';', '  expect(' + check + ').to.equal(true);');
  for (const [key,value] of Object.entries(save)) lines.push('  ' + (bru ? 'bru.setVar' : 'pm.variables.set') + "('" + key + "', " + value + ');');
  lines.push('});');
  return lines;
}
cases.forEach((c,i) => {
  const {name,method,path,token,body,internal} = c;
  const url = (internal ? '{{direct_url}}' : '{{public_url}}') + path;
  const headers = {};
  if (token) headers.Authorization = 'Bearer ' + (token === 'invalid' ? 'malformed' : '{{'+token+'}}');
  if (body) headers['Content-Type'] = 'application/json';
  const parts = [block('meta','name: '+name+'\ntype: http\nseq: '+(i+1)),
    block(method.toLowerCase(), 'url: '+url+'\nbody: '+(body ? 'json':'none')+'\nauth: none')];
  if (token) parts.push(block('headers',Object.entries(headers).map(([k,v]) => k+': '+v).join('\n')));
  if (body) parts.push(block('body:json',json(body)));
  parts.push(block('tests',tests(c,true).join('\n')));
  files.set(bruno+String(i+1).padStart(2,'0')+'-'+name.toLowerCase().replaceAll(' ','-')+'.bru',parts.join('\n\n'));
  const request = {method,url,header:Object.entries(headers).map(([key,value])=>({key,value}))};
  if (body) request.body = {mode:'raw',raw:json(body),options:{raw:{language:'json'}}};
  postman.item.push({name,request,event:[{listen:'test',script:{type:'text/javascript',exec:tests(c,false)}}]});
});
files.set('collection-service.postman_collection.json',json(postman));
const verify = process.argv.includes('--check');
if (!verify) mkdirSync(bruno+'environments',{recursive:true});
for (const [file, text] of files) {
  if (verify) assert.equal(readFileSync(file,'utf8').replaceAll('\r\n','\n'),text+'\n',file);
  else writeFileSync(file,text+'\n');
}
for (const file of readdirSync(bruno)) if (file.endsWith('.bru')) assert(files.has(bruno+file), 'Unexpected request: '+file);
console.log(operations.size+' operations, '+cases.length+' cases. Both exports match.');
