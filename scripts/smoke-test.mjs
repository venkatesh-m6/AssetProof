#!/usr/bin/env node
// End-to-end smoke test of a RUNNING AssetProof backend: the full critical workflow,
// permissions, tenant isolation and the MCP endpoint. Creates new test organisations each run.
//
//   node scripts/smoke-test.mjs                      # against http://localhost:8080
//   BASE_URL=https://api.example.com node scripts/smoke-test.mjs
//
// Requires Node 18+ (built-in fetch). Exit code is non-zero if any check fails.

const BASE = (process.env.BASE_URL ?? 'http://localhost:8080').replace(/\/$/, '');
const TZ = 'Asia/Kolkata';
const today = new Intl.DateTimeFormat('en-CA', { timeZone: TZ }).format(new Date());
const run = Math.random().toString(36).slice(2, 8);
let passed = 0;
let failed = 0;

function check(name, condition, detail) {
  if (condition) {
    passed++;
    console.log(`  ✓ ${name}`);
  } else {
    failed++;
    console.log(`  ✗ ${name}${detail ? `\n      ${JSON.stringify(detail).slice(0, 400)}` : ''}`);
  }
}

async function api(method, path, token, body) {
  const res = await fetch(`${BASE}/api/v1${path}`, {
    method,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}) },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const text = await res.text();
  let json = {};
  try {
    json = text ? JSON.parse(text) : {};
  } catch {
    json = { raw: text };
  }
  return { status: res.status, body: json, data: json.data };
}

let rpcId = 1;
async function mcp(token, method, params) {
  const res = await fetch(`${BASE}/mcp`, {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      Accept: 'application/json, text/event-stream',
      ...(token ? { Authorization: `Bearer ${token}` } : {}),
    },
    body: JSON.stringify({ jsonrpc: '2.0', id: rpcId++, method, params }),
  });
  const text = await res.text();
  return { status: res.status, body: text ? JSON.parse(text) : {} };
}
const tool = async (token, name, args) => (await mcp(token, 'tools/call', { name, arguments: args })).body.result;

async function registerOrg(label) {
  const r = await api('POST', '/auth/register', null, {
    organisationName: `${label} ${run}`,
    adminName: 'Smoke Admin',
    adminEmail: `admin-${label.toLowerCase()}-${run}@example.com`,
    password: 'Admin12345',
    country: 'India',
    timezone: TZ,
  });
  return r;
}

async function createUser(adminToken, role, locationIds) {
  const email = `${role.toLowerCase()}-${run}-${Math.random().toString(36).slice(2, 6)}@example.com`;
  const created = await api('POST', '/users', adminToken, { fullName: `${role} ${run}`, email, role, locationIds });
  const temp = created.data?.temporaryPassword;
  const login = await api('POST', '/auth/login', null, { email, password: temp });
  const blocked = await api('GET', '/work-orders', login.data?.token);
  const changed = await api('POST', '/auth/change-password', login.data?.token, { currentPassword: temp, newPassword: 'Changed1234' });
  return { created, login, blocked, token: changed.data?.token, id: created.data?.user?.id };
}

async function main() {
  console.log(`AssetProof smoke test against ${BASE} (today in ${TZ}: ${today})\n`);

  console.log('Health and authentication');
  const health = await api('GET', '/health');
  check('health endpoint responds', health.status === 200 && health.data?.status === 'UP', health.body);
  check('protected endpoint rejects anonymous calls', (await api('GET', '/assets')).status === 401);
  const reg = await registerOrg('Smoke');
  check('organisation registration', reg.status === 201, reg.body);
  const admin = reg.data?.token;
  check('initial user is Admin', reg.data?.user?.role === 'ADMIN');
  check('duplicate registration rejected', (await registerOrg('Smoke')).status === 409);
  check('invalid credentials rejected', (await api('POST', '/auth/login', null, { email: `admin-smoke-${run}@example.com`, password: 'Wrong12345' })).status === 401);

  console.log('\nLocations and users');
  const loc = await api('POST', '/locations', admin, { name: `Main campus ${run}`, country: 'India' });
  check('location created', loc.status === 201, loc.body);
  const loc2 = await api('POST', '/locations', admin, { name: `Annexe ${run}`, country: 'India' });
  const manager = await createUser(admin, 'MANAGER', [loc.data.id]);
  const tech = await createUser(admin, 'TECHNICIAN', [loc.data.id, loc2.data.id]);
  check('user created with a temporary password', !!manager.created.data?.temporaryPassword && manager.created.data.user.mustChangePassword === true);
  check('temporary password must be changed first', tech.blocked.status === 403 && tech.blocked.body.error?.code === 'PASSWORD_CHANGE_REQUIRED');
  check('first-login password change succeeds', !!tech.token && !!manager.token);
  check('technician assigned to multiple locations', tech.created.data?.user?.locationIds?.length === 2);

  console.log('\nAssets');
  const asset = await api('POST', '/assets', manager.token, { locationId: loc.data.id, assetCode: `GEN-${run}`, name: 'Generator', category: 'Power' });
  check('manager registers an asset', asset.status === 201, asset.body);
  check('duplicate asset code rejected', (await api('POST', '/assets', admin, { locationId: loc.data.id, assetCode: `GEN-${run}`, name: 'Dup', category: 'Power' })).status === 409);
  check('manager cannot use an unassigned location', (await api('POST', '/assets', manager.token, { locationId: loc2.data.id, assetCode: `X-${run}`, name: 'X', category: 'X' })).status === 403);
  check('technician cannot create assets', (await api('POST', '/assets', tech.token, { locationId: loc.data.id, assetCode: `T-${run}`, name: 'T', category: 'T' })).status === 403);

  console.log('\nSchedule and automatic generation');
  const sched = await api('POST', '/schedules', manager.token, { assetId: asset.data.id, name: 'Weekly service', frequencyType: 'WEEKLY', intervalValue: 1, startDate: today });
  check('schedule created, due today', sched.status === 201 && sched.data?.nextDueDate === today, sched.body);
  const gen1 = await api('POST', '/schedules/run-generation', admin);
  const gen2 = await api('POST', '/schedules/run-generation', admin);
  check('due occurrence generates a work order', gen1.data?.workOrdersCreated >= 1, gen1.body);
  check('repeated runs create no duplicates', gen2.data?.workOrdersCreated === 0, gen2.body);
  const generated = (await api('GET', `/work-orders?assetId=${asset.data.id}`, manager.token)).data;
  check('exactly one work order for the occurrence', generated?.totalItems === 1, generated);
  const wo = generated.items[0].id;

  console.log('\nExecution, submission and review');
  check('technician cannot see unassigned work', (await api('GET', `/work-orders/${wo}`, tech.token)).status === 403);
  check('assign technician', (await api('POST', `/work-orders/${wo}/assign`, manager.token, { technicianId: tech.id })).data?.status === 'ASSIGNED');
  check('technician starts work', (await api('POST', `/work-orders/${wo}/start`, tech.token)).data?.status === 'IN_PROGRESS');
  check('invalid transition rejected (reopen in progress work)', (await api('POST', `/work-orders/${wo}/reopen`, manager.token, { reason: 'x' })).status === 422);
  check('submission requires completion notes', (await api('POST', `/work-orders/${wo}/submit`, tech.token, { completionNotes: '' })).status === 400);
  check('technician submits', (await api('POST', `/work-orders/${wo}/submit`, tech.token, { completionNotes: 'Oil and filter changed' })).data?.status === 'SUBMITTED');
  check('technician cannot approve', (await api('POST', `/work-orders/${wo}/review`, tech.token, { decision: 'APPROVE' })).status === 403);
  check('return requires a reason', (await api('POST', `/work-orders/${wo}/review`, manager.token, { decision: 'RETURN' })).status === 422);
  check('manager returns work', (await api('POST', `/work-orders/${wo}/review`, manager.token, { decision: 'RETURN', comments: 'Add part number' })).data?.status === 'IN_PROGRESS');
  await api('POST', `/work-orders/${wo}/submit`, tech.token, { completionNotes: 'Filter FX-200 fitted' });
  check('manager approves', (await api('POST', `/work-orders/${wo}/review`, manager.token, { decision: 'APPROVE' })).data?.status === 'COMPLETED');
  check('manager reopens completed work', (await api('POST', `/work-orders/${wo}/reopen`, manager.token, { reason: 'Tripped again' })).data?.status === 'IN_PROGRESS');
  const detail = (await api('GET', `/work-orders/${wo}`, manager.token)).data;
  check('review history preserved after reopening', detail?.reviews?.length === 3 && detail?.submissions?.length === 2, detail?.reviews);

  console.log('\nInspection failure and repair');
  const insp = await api('POST', '/work-orders', manager.token, {
    assetId: asset.data.id, workType: 'INSPECTION', title: 'Safety inspection', priority: 'HIGH', dueDate: today, assignedTo: tech.id,
    checklistItems: [{ description: 'Emergency stop' }, { description: 'Exhaust leak' }],
  });
  check('inspection created with checklist', insp.status === 201, insp.body);
  await api('POST', `/work-orders/${insp.data.id}/start`, tech.token);
  const items = (await api('GET', `/work-orders/${insp.data.id}/checklist`, tech.token)).data;
  check('required checklist cannot be skipped', (await api('POST', `/work-orders/${insp.data.id}/submit`, tech.token, { completionNotes: 'x', checklistResults: [{ checklistItemId: items[0].id, result: 'PASS' }] })).status === 422);
  const sub = await api('POST', `/work-orders/${insp.data.id}/submit`, tech.token, {
    completionNotes: 'Exhaust leak found',
    checklistResults: [{ checklistItemId: items[0].id, result: 'PASS' }, { checklistItemId: items[1].id, result: 'FAIL', notes: 'Leak at manifold' }],
  });
  check('failed inspection submitted as FAILED', sub.data?.inspectionOutcome === 'FAILED', sub.body);
  await api('POST', `/work-orders/${insp.data.id}/review`, manager.token, { decision: 'APPROVE' });
  const repair = await api('POST', `/work-orders/${insp.data.id}/repair-work-order`, manager.token, {});
  check('separate repair work order linked to inspection', repair.status === 201 && repair.data?.originWorkOrderId === insp.data.id, repair.body);

  console.log('\nDashboard and history');
  const summary = await api('GET', '/dashboard/summary', manager.token);
  check('dashboard summary available', summary.status === 200 && typeof summary.data?.totalActiveAssets === 'number', summary.body);
  const history = (await api('GET', `/assets/${asset.data.id}/history?size=100`, manager.token)).data?.items ?? [];
  const actions = new Set(history.map((h) => h.action));
  check('asset history records the workflow', ['WORK_ORDER_GENERATED', 'WORK_ORDER_APPROVED', 'WORK_ORDER_REOPENED', 'INSPECTION_SUBMITTED'].every((a) => actions.has(a)), [...actions]);

  console.log('\nRetirement and reactivation');
  await api('PATCH', `/assets/${asset.data.id}/status`, manager.token, { status: 'RETIRED', reason: 'Replaced' });
  check('retiring pauses schedules', (await api('GET', `/schedules/${sched.data.id}`, manager.token)).data?.status === 'PAUSED');
  check('retired asset cannot get new work', (await api('POST', '/work-orders', manager.token, { assetId: asset.data.id, workType: 'REPAIR', title: 'x', priority: 'LOW', dueDate: today })).status === 422);
  await api('PATCH', `/assets/${asset.data.id}/status`, manager.token, { status: 'ACTIVE' });
  check('reactivated asset can be scheduled again', (await api('POST', `/schedules/${sched.data.id}/resume`, manager.token)).data?.status === 'ACTIVE');

  console.log('\nTenant isolation');
  const other = await registerOrg('Other');
  check('other organisation cannot read the asset', (await api('GET', `/assets/${asset.data.id}`, other.data.token)).status === 404);
  check('other organisation cannot read the work order', (await api('GET', `/work-orders/${wo}`, other.data.token)).status === 404);

  console.log('\nMCP (Claude integration)');
  const mcpToken = (await api('POST', '/auth/mcp-token', admin)).data?.token;
  check('MCP token issued', !!mcpToken);
  check('MCP rejects anonymous calls', (await mcp(null, 'tools/list')).status === 401);
  const init = await mcp(mcpToken, 'initialize', { protocolVersion: '2025-06-18', capabilities: {}, clientInfo: { name: 'smoke', version: '1' } });
  check('MCP initialize', init.body.result?.serverInfo?.name === 'assetproof', init.body);
  const tools = (await mcp(mcpToken, 'tools/list')).body.result?.tools?.map((t) => t.name) ?? [];
  const required = ['create_asset', 'get_asset', 'list_assets', 'update_asset', 'create_maintenance_schedule', 'list_due_work', 'list_overdue_work', 'create_work_order', 'assign_work_order', 'update_work_order', 'submit_work_order', 'review_work_order', 'get_asset_history'];
  check(`MCP lists all ${required.length} required tools`, required.every((t) => tools.includes(t)), tools);
  const viaClaude = await tool(mcpToken, 'create_asset', { name: 'Chiller', assetCode: `CH-${run}`, category: 'HVAC', locationId: loc.data.id });
  const claudeAssetId = viaClaude?.structuredContent?.data?.id;
  check('Claude creates a real asset', viaClaude?.isError === false && !!claudeAssetId, viaClaude);
  check('Claude-created asset visible in the dashboard API', (await api('GET', `/assets/${claudeAssetId}`, manager.token)).data?.assetCode === `CH-${run}`);
  await api('PUT', `/assets/${claudeAssetId}`, admin, { locationId: loc.data.id, assetCode: `CH-${run}`, name: 'Main chiller', category: 'HVAC' });
  check('dashboard edit visible through MCP', (await tool(mcpToken, 'get_asset', { assetId: claudeAssetId }))?.structuredContent?.data?.name === 'Main chiller');
  const techMcp = (await api('POST', '/auth/mcp-token', tech.token)).data?.token;
  const denied = await tool(techMcp, 'create_asset', { name: 'X', assetCode: `NO-${run}`, category: 'X', locationId: loc.data.id });
  check('MCP enforces role permissions', denied?.isError === true, denied);
  const audit = (await api('GET', '/audit-logs?channel=MCP&size=50', admin)).data?.items ?? [];
  check('MCP operations are audited', audit.some((a) => a.action === 'ASSET_CREATED' && a.entityId === claudeAssetId), audit.slice(0, 3));
  check('MCP token not accepted by REST API', (await api('GET', '/assets', mcpToken)).status === 401);

  console.log(`\n${passed} passed, ${failed} failed`);
  process.exit(failed ? 1 : 0);
}

main().catch((e) => {
  console.error('\nSmoke test aborted:', e.message);
  console.error('Is the backend running at', BASE, '?');
  process.exit(2);
});
