import test from 'node:test';
import assert from 'node:assert/strict';

const workerModule = await import('./index.mjs').catch(() => null);
const worker = workerModule?.default;
const createFingerprint = workerModule?.createFingerprint;

const validReport = () => ({
  schemaVersion: 1,
  appVersion: '0.2.0-nightly.163',
  versionCode: 163,
  androidApi: 33,
  abi: 'arm64-v8a',
  reason: 'native_crash',
  occurredAt: 1797667200000,
  traceAvailable: true,
});

function createEnv({ token = 'test-token', rateAllowed = true, existingIssues = [], comments = [] } = {}) {
  const calls = [];
  const env = {
    GITHUB_TOKEN: token,
    CRASH_RATE_LIMITER: { limit: async () => ({ success: rateAllowed }) },
    fetchImpl: async (input, init = {}) => {
      const url = new URL(input);
      const method = init.method ?? 'GET';
      calls.push({ url: url.toString(), method, body: init.body ? JSON.parse(init.body) : null });
      if (url.pathname === '/search/issues' && method === 'GET') {
        return Response.json({ items: existingIssues });
      }
      if (url.pathname === '/repos/snowgemm/openmini/issues' && method === 'POST') {
        const issue = { number: 42, html_url: 'https://github.com/snowgemm/openmini/issues/42', ...JSON.parse(init.body) };
        return Response.json(issue, { status: 201 });
      }
      if (url.pathname.endsWith('/comments') && method === 'POST') {
        comments.push(JSON.parse(init.body));
        return Response.json({ id: 99 }, { status: 201 });
      }
      return Response.json({ message: 'not found' }, { status: 404 });
    },
  };
  return { env, calls, comments };
}

async function submit(payload, env, extra = {}) {
  return worker.fetch(new Request('https://worker.example/v1/crash-reports', {
    method: 'POST',
    headers: { 'content-type': 'application/json', 'cf-connecting-ip': '192.0.2.20', ...extra },
    body: JSON.stringify(payload),
  }), env);
}

test('exports a module Worker fetch handler', () => {
  assert.equal(typeof worker?.fetch, 'function');
});

test('creates one sanitized GitHub issue for a valid crash report', async () => {
  assert.ok(worker);
  const { env, calls } = createEnv();
  const response = await submit(validReport(), env);
  assert.equal(response.status, 201);
  const result = await response.json();
  assert.equal(result.ok, true);
  assert.equal(result.issueNumber, 42);
  const createCall = calls.find((call) => call.method === 'POST' && call.url.endsWith('/issues'));
  assert.deepEqual(createCall.body.labels, ['bug']);
  assert.match(createCall.body.title, /^\[Crash\] [a-f0-9]{64} — native_crash/);
  assert.match(createCall.body.body, /arm64-v8a/);
  assert.doesNotMatch(createCall.body.body, /192\.0\.2\.20|prompt|api.?key/i);
});

test('rejects unknown fields and unsupported values before GitHub access', async () => {
  assert.ok(worker);
  const { env, calls } = createEnv();
  const invalid = { ...validReport(), conversation: 'must not be accepted' };
  const response = await submit(invalid, env);
  assert.equal(response.status, 400);
  assert.equal(calls.length, 0);

  const badReason = await submit({ ...validReport(), reason: 'segfault' }, env);
  assert.equal(badReason.status, 400);
  assert.equal(calls.length, 0);
});

test('requires JSON POST at the exact endpoint', async () => {
  assert.ok(worker);
  const { env } = createEnv();
  const get = await worker.fetch(new Request('https://worker.example/v1/crash-reports'), env);
  assert.equal(get.status, 405);
  const wrongPath = await worker.fetch(new Request('https://worker.example/anything', { method: 'POST' }), env);
  assert.equal(wrongPath.status, 404);
  const wrongType = await worker.fetch(new Request('https://worker.example/v1/crash-reports', {
    method: 'POST', headers: { 'content-type': 'text/plain' }, body: '{}',
  }), env);
  assert.equal(wrongType.status, 415);
});

test('rejects oversized request bodies', async () => {
  assert.ok(worker);
  const { env, calls } = createEnv();
  const body = JSON.stringify({ ...validReport(), extra: 'x'.repeat(4096) });
  const response = await worker.fetch(new Request('https://worker.example/v1/crash-reports', {
    method: 'POST', headers: { 'content-type': 'application/json' }, body,
  }), env);
  assert.equal(response.status, 413);
  assert.equal(calls.length, 0);
});

test('fails closed when the GitHub secret or limiter binding is missing', async () => {
  assert.ok(worker);
  const missingToken = createEnv({ token: '' });
  const response = await submit(validReport(), missingToken.env);
  assert.equal(response.status, 503);
  assert.equal(missingToken.calls.length, 0);

  const missingLimiter = createEnv();
  delete missingLimiter.env.CRASH_RATE_LIMITER;
  const responseWithoutLimiter = await submit(validReport(), missingLimiter.env);
  assert.equal(responseWithoutLimiter.status, 503);
});

test('enforces the configured rate limit before contacting GitHub', async () => {
  assert.ok(worker);
  const { env, calls } = createEnv({ rateAllowed: false });
  const response = await submit(validReport(), env);
  assert.equal(response.status, 429);
  assert.equal(calls.length, 0);
});

test('groups matching crash reports into the existing issue without creating another', async () => {
  assert.ok(worker);
  assert.equal(typeof createFingerprint, 'function');
  const report = validReport();
  const fingerprint = await createFingerprint(report);
  const { env, calls, comments } = createEnv({
    existingIssues: [{
      number: 7,
      html_url: 'https://github.com/snowgemm/openmini/issues/7',
      title: `[Crash] ${fingerprint} — native_crash`,
      body: `<!-- openmini-crash-fingerprint:${fingerprint} -->`,
      state: 'open',
    }],
  });
  const response = await submit(report, env);
  assert.equal(response.status, 200);
  assert.equal((await response.json()).duplicate, true);
  assert.equal(calls.filter((call) => call.method === 'POST' && call.url.endsWith('/issues')).length, 0);
  assert.equal(comments.length, 1);
  assert.doesNotMatch(comments[0].body, /192\.0\.2\.20|prompt|api.?key/i);
});
