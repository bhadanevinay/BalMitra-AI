import { afterEach, beforeEach, describe, expect, it } from 'vitest';
import type { Server } from 'node:http';
import { randomUUID } from 'node:crypto';
import { Env } from '../src/config.js';
import { createApp } from '../src/app.js';
import { DemoStore } from '../src/store.js';
import { CuratedDemoProvider } from '../src/providers.js';
import { LearningService } from '../src/service.js';

let server: Server, base: string, token: string;
const config = Env.parse({
  DEMO_MODE: 'true',
  DEMO_SESSION_SECRET: 'tests-only-synthetic-session-secret',
  CLEANUP_SECRET: 'tests-only-cleanup-scheduler-secret',
});

async function request(path: string, method = 'GET', body?: unknown, auth = token, extra: Record<string, string> = {}) {
  const r = await fetch(base + path, {
    method,
    headers: { ...(auth ? { Authorization: `Bearer ${auth}` } : {}), 'Content-Type': 'application/json', ...extra },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  return { status: r.status, body: (await r.json()) as any, headers: r.headers };
}

beforeEach(async () => {
  const store = await new DemoStore().init();
  const app = createApp(
    config,
    new LearningService(store, config, await CuratedDemoProvider.load()),
    async t => {
      if (t === 'real-token') return { uid: 'real-parent', auth_time: Date.now() / 1000 };
      throw Error('bad');
    },
  );
  server = app.listen(0, '127.0.0.1');
  await new Promise<void>(resolve => server.once('listening', resolve));
  base = `http://127.0.0.1:${(server.address() as any).port}`;
  token = (await request('/v1/demo/session', 'POST', {})).body.token;
});

afterEach(async () => {
  server.closeAllConnections();
  await new Promise<void>(resolve => server.close(() => resolve()));
});

describe('HTTP API', () => {
  it('exposes minimal health and safe configuration', async () => {
    expect((await request('/health')).body).toEqual({ status: 'ok' });
    const c = await request('/v1/config');
    expect(c.body.productionOnboarding).toBe(true);
    expect(c.body.consentRequired).toBe(false);
    expect(JSON.stringify(c.body)).not.toContain(config.DEMO_SESSION_SECRET);
  });

  it('rejects unauthenticated and forged tokens', async () => {
    expect((await request('/v1/profiles', 'GET', undefined, '')).status).toBe(401);
    expect((await request('/v1/profiles', 'GET', undefined, 'demo.bad.forged')).status).toBe(401);
  });

  it('admits verified Firebase users directly without parental verification gate', async () => {
    expect((await request('/v1/consent', 'GET', undefined, 'real-token')).body.state).toBe('not_required');
    expect((await request('/v1/profiles', 'GET', undefined, 'real-token')).status).toBe(200);
    const created = await request('/v1/profiles', 'POST', { nickname: 'Kavya', standard: 7, language: 'en', avatar: 'owl' }, 'real-token');
    expect(created.status).toBe(201);
    expect(created.body.nickname).toBe('Kavya');
  });

  it('exercises profile -> lesson -> quiz -> history -> delete', async () => {
    const p = await request('/v1/profiles', 'POST', { nickname: 'Explorer', standard: 5, language: 'mr', avatar: 'owl' });
    expect(p.status).toBe(201);
    const id = p.body.id;
    const l = await request('/v1/lessons', 'POST', { profileId: id, text: 'जलचक्र', synthetic: true }, token, {
      'Idempotency-Key': randomUUID(),
    });
    expect(l.status).toBe(201);
    const lesson = l.body;
    const result = await request(`/v1/lessons/${lesson.id}/quiz-result?profileId=${id}`, 'POST', {
      answers: lesson.content.quiz.map((q: any) => ({ questionId: q.id, optionId: q.correctOptionId })),
    });
    expect(result.body.correct).toBe(3);
    expect((await request(`/v1/lessons?profileId=${id}`)).body.items).toHaveLength(1);
    expect((await request(`/v1/lessons/${lesson.id}/narration?profileId=${id}`, 'POST', {})).body.source).toBe('native');
    expect((await request(`/v1/lessons/${lesson.id}?profileId=${id}`, 'DELETE')).status).toBe(200);
    expect((await request(`/v1/lessons/${lesson.id}?profileId=${id}`)).status).toBe(404);
  });

  it('accepts >20kb OCR JSON payloads for image input while rejecting >500 chars for typed text', async () => {
    const p = await request('/v1/profiles', 'POST', { nickname: 'Explorer', standard: 6, language: 'mr', avatar: 'fox' });
    expect(p.status).toBe(201);
    const id = p.body.id;
    const tooLongText = await request(
      '/v1/lessons',
      'POST',
      { profileId: id, text: 'a'.repeat(501), inputType: 'text', synthetic: true },
      token,
      { 'Idempotency-Key': randomUUID() },
    );
    expect(tooLongText.status).toBe(422);

    const largeHindiOcr = `${'जलचक्र और वाष्पीकरण की पूरी जानकारी। '.repeat(800)} जलचक्र`;
    expect(Buffer.byteLength(largeHindiOcr, 'utf8')).toBeGreaterThan(25000);
    const largeOcrResp = await request(
      '/v1/lessons',
      'POST',
      { profileId: id, text: largeHindiOcr, inputType: 'image', synthetic: true },
      token,
      { 'Idempotency-Key': randomUUID() },
    );
    expect(largeOcrResp.status).toBe(201);
  });

  it('protects cleanup using a separate secret', async () => {
    expect((await request('/internal/cleanup', 'POST', {})).status).toBe(401);
    expect((await request('/internal/cleanup', 'POST', {}, config.CLEANUP_SECRET)).status).toBe(200);
  });

  it('keeps deletion status owner-only before and after cleanup', async () => {
    const deletion = await request('/v1/consent/withdraw', 'POST', {});
    expect(deletion.status).toBe(202);
    const path = `/v1/deletion-status/${deletion.body.jobId}`;
    expect((await request(path)).body.status).toBe('pending');
    const other = (await request('/v1/demo/session', 'POST', {})).body.token;
    expect((await request(path, 'GET', undefined, other)).status).toBe(404);
    await request('/internal/cleanup', 'POST', {}, config.CLEANUP_SECRET);
    expect((await request(path)).body.status).toBe('done');
    expect((await request(path, 'GET', undefined, other)).status).toBe(404);
  });

  it('provides consistent errors without stack traces', async () => {
    const r = await request('/v1/profiles', 'POST', {
      nickname: 'personal child name',
      standard: 11,
      language: 'xx',
      uid: 'forged',
    });
    expect(r.status).toBe(422);
    expect(r.body.error.requestId).toBeTruthy();
    expect(r.body.error.messageKey).toBe('errors.invalid_request');
    expect(r.body.error.stack).toBeUndefined();
  });
});
