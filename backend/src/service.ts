import { createHash, randomUUID } from 'node:crypto';
import {
  ApiError,
  Generation,
  LessonContract,
  type LessonContent,
  ProfileInput,
  Result,
  normalizeOcrInput,
  scoreQuiz,
  validateInputTopic,
} from './contracts.js';
import type { Config } from './config.js';
import type { Doc, Store } from './store.js';
import {
  type EducationProvider,
  type GenerationInput,
  type NarrationEngine,
  RoutingEducationProvider,
} from './providers.js';

export type Identity = { uid: string; demo: boolean; authTime: number };
const DAY = 86400000;
export const hash = (s: string) => createHash('sha256').update(s).digest('hex');

export type AudioStorageClient = {
  isConfigured(): boolean;
  upload(key: string, bytes: Buffer, mime?: string): Promise<void>;
  signedUrl(key: string, expiresAt: number): Promise<string>;
};

export class LearningService {
  constructor(
    public store: Store,
    public config: Config,
    private provider: EducationProvider,
    public now: () => number = Date.now,
    private removeAudio: (key: string) => Promise<void> = async () => {},
    private narration?: NarrationEngine,
    private audioStorage?: AudioStorageClient,
    private removeAuthUser: (uid: string) => Promise<void> = async () => {},
  ) {}

  private retentionMs() {
    return this.config.RETENTION_DAYS * DAY;
  }

  parentPath(i: Identity) {
    return `parents/${i.uid}`;
  }

  profilePath(i: Identity, id: string) {
    if (!/^[\da-f-]{36}$/i.test(id)) throw new ApiError(404, 'profile_not_found');
    return `${this.parentPath(i)}/profiles/${id}`;
  }

  async allowed(i: Identity) {
    const revoked = await this.store.get(`revocations/${hash(i.uid)}`);
    if (revoked && revoked.expiresAt > this.now()) throw new ApiError(403, 'account_disabled');
    const parent = await this.store.get(this.parentPath(i));
    if (parent?.disabled) throw new ApiError(403, 'account_disabled');
    if (i.demo) {
      if (!this.config.DEMO_MODE || !i.uid.startsWith('demo_')) throw new ApiError(403, 'demo_isolated');
      return;
    }
    // Authenticated users are admitted directly without child-verification or parental gates.
  }

  recent(_i: Identity) {
    // Parental re-authentication gate removed for streamlined adult/student usage.
  }

  async profile(i: Identity, id: string) {
    await this.allowed(i);
    const path = this.profilePath(i, id);
    const p = await this.store.get(path);
    if (!p || p.deleted) throw new ApiError(404, 'profile_not_found');
    return { path, data: p };
  }

  async profiles(i: Identity) {
    await this.allowed(i);
    return (await this.store.list(`${this.parentPath(i)}/profiles`)).filter(p => !p.data.deleted).map(p => p.data);
  }

  async createProfile(i: Identity, body: unknown) {
    await this.allowed(i);
    const value = ProfileInput.parse(body);
    if (i.demo && !['Explorer', 'Mitra', 'Asha'].includes(value.nickname)) throw new ApiError(422, 'synthetic_names_only');
    const id = randomUUID();
    const pp = this.parentPath(i);
    return this.store.atomic(async tx => {
      const parent = await tx.get(pp);
      if (parent?.disabled) throw new ApiError(403, 'account_disabled');
      if ((parent?.profileIds?.length ?? 0) >= this.config.MAX_PROFILES) throw new ApiError(429, 'profile_limit');
      const p = { id, ...value, createdAt: this.now(), synthetic: i.demo };
      tx.set(`${pp}/profiles/${id}`, p);
      tx.set(pp, { ...parent, profileIds: [...(parent?.profileIds ?? []), id], synthetic: i.demo });
      return p;
    });
  }

  async patchProfile(i: Identity, id: string, body: unknown) {
    const p = await this.profile(i, id);
    const value = ProfileInput.parse(body);
    if (i.demo && !['Explorer', 'Mitra', 'Asha'].includes(value.nickname)) throw new ApiError(422, 'synthetic_names_only');
    await this.store.atomic(async tx => {
      tx.set(p.path, { ...p.data, ...value });
    });
    return { ...p.data, ...value };
  }

  async consent(i: Identity): Promise<{ state: string; verificationRequired: boolean; verificationAvailable: boolean; [key: string]: unknown }> {
    const c = await this.store.get(`consents/${i.uid}`);
    if (c?.state === 'withdrawn') {
      return { ...c, state: 'withdrawn', verificationRequired: false, verificationAvailable: false };
    }
    return {
      ...(c ?? {}),
      state: c?.state === 'verified' ? 'verified' : 'not_required',
      verificationRequired: false,
      verificationAvailable: false,
    };
  }

  async startConsent(i: Identity) {
    await this.allowed(i);
    const record = { state: 'verified', startedAt: this.now(), verifiedAt: this.now(), verificationRequired: false, verificationAvailable: false };
    await this.store.atomic(async tx => {
      tx.set(`consents/${i.uid}`, record);
    });
    return record;
  }

  async verifyConsent(i: Identity) {
    await this.allowed(i);
    const record = {
      state: 'verified',
      verifiedAt: this.now(),
      expiresAt: this.now() + 365 * DAY,
      verificationRequired: false,
      verificationAvailable: false,
    };
    await this.store.atomic(async tx => {
      tx.set(`consents/${i.uid}`, record);
    });
    return record;
  }

  async withdraw(i: Identity) {
    const id = randomUUID();
    await this.store.atomic(async tx => {
      const p = await tx.get(this.parentPath(i));
      tx.set(`consents/${i.uid}`, { state: 'withdrawn', withdrawnAt: this.now() });
      tx.set(this.parentPath(i), { ...p, disabled: true });
      tx.set(`revocations/${hash(i.uid)}`, { expiresAt: this.now() + DAY });
      tx.set(`cleanupJobs/${id}`, { id, kind: 'account', uid: i.uid, status: 'pending', createdAt: this.now() });
    });
    return { status: 'pending', jobId: id, accessRevoked: true };
  }

  async generate(
    i: Identity,
    raw: unknown,
    idempotency: string,
    signal?: AbortSignal,
    image?: { data: Buffer; hash: string },
  ) {
    try {
      const input = Generation.parse(raw);
      const p = await this.profile(i, input.profileId);
      if (i.demo && !input.synthetic) throw new ApiError(422, 'synthetic_only');
      const text = validateInputTopic(input.text, input.inputType);
      if (input.inputType === 'image' && !image && !text) throw new ApiError(422, 'needs_clearer_image');
      if (!/^[a-zA-Z\d_-]{16,100}$/.test(idempotency)) throw new ApiError(422, 'idempotency_key_required');
      const now = this.now();
      const retention = this.retentionMs();
      const day = new Date(now).toISOString().slice(0, 10);
      const usesImageVision = Boolean(image);
      const isLiveAi = !i.demo && this.config.AI_PROVIDER_ENABLED;
      const modelTag = isLiveAi ? (usesImageVision ? `${this.config.GROQ_MODEL_ID}+${this.config.GEMINI_MODEL_ID}` : this.config.GROQ_MODEL_ID) : 'curated-v1';
      const fingerprint = hash(
        JSON.stringify([input.profileId, text, input.action, p.data.standard, p.data.language, modelTag, image?.hash ?? '']),
      );
      const reqPath = `requests/${hash(`${i.uid}:${idempotency}`)}`;
      const cachePath = `requests/${hash(`${i.uid}:${input.profileId}:cache:${fingerprint}`)}`;
      const profileBucket = `usage/${hash(`${i.uid}:${input.profileId}:${day}`)}`;
      const parentBucket = `usage/${hash(`${i.uid}:${day}`)}`;
      const leasePath = `usage/${hash(`${i.uid}:${input.profileId}:lease`)}`;
      const globalPath = `usage/${hash(`${isLiveAi ? 'ai' : 'demo'}:${day}`)}`;
      const lessonId = randomUUID();
      const lessonPath = `${p.path}/lessons/${lessonId}`;

      const existing = await this.store.atomic(async tx => {
        const [r, cache, pb, ub, lease, global, parent, profile] = await Promise.all(
          [reqPath, cachePath, profileBucket, parentBucket, leasePath, globalPath, this.parentPath(i), p.path].map(k => tx.get(k)),
        );
        if (parent?.disabled || profile?.deleted) throw new ApiError(403, 'access_revoked');
        if (r) {
          if (r.fingerprint !== fingerprint) throw new ApiError(409, 'idempotency_conflict');
          if (r.status === 'done') return r.lessonPath as string;
          throw new ApiError(409, r.leaseUntil > now ? 'request_in_progress' : 'request_interrupted', false, 10);
        }
        if (cache?.status === 'done' && cache.expiresAt > now) {
          const l = await tx.get(cache.lessonPath);
          if (l && l.expiresAt > now) return cache.lessonPath as string;
        }
        if (lease && lease.until > now) throw new ApiError(429, 'generation_in_progress', true, Math.ceil((lease.until - now) / 1000));
        if (pb?.lastAt && now - pb.lastAt < 10000) throw new ApiError(429, 'cooldown', true, Math.ceil((10000 - now + pb.lastAt) / 1000));
        if ((pb?.count ?? 0) >= this.config.DAILY_PROFILE_LIMIT || (ub?.count ?? 0) >= this.config.DAILY_PARENT_LIMIT || (usesImageVision && (pb?.images ?? 0) >= this.config.DAILY_IMAGE_LIMIT)) {
          throw new ApiError(429, 'daily_limit', false, Math.ceil((Date.parse(`${day}T00:00:00Z`) + DAY - now) / 1000));
        }
        if (isLiveAi) {
          if (this.config.DAILY_GLOBAL_AI_LIMIT > 0 && (global?.count ?? 0) >= this.config.DAILY_GLOBAL_AI_LIMIT) {
            throw new ApiError(429, 'daily_limit', false, Math.ceil((Date.parse(`${day}T00:00:00Z`) + DAY - now) / 1000));
          }
        } else if ((global?.count ?? 0) >= 1000) {
          throw new ApiError(429, 'demo_capacity');
        }
        tx.set(profileBucket, {
          count: (pb?.count ?? 0) + 1,
          images: (pb?.images ?? 0) + (usesImageVision ? 1 : 0),
          lastAt: now,
          expiresAt: now + retention,
        });
        tx.set(parentBucket, { count: (ub?.count ?? 0) + 1, expiresAt: now + retention });
        tx.set(globalPath, { count: (global?.count ?? 0) + 1, expiresAt: now + retention });
        tx.set(leasePath, { until: now + 90000, request: reqPath, expiresAt: now + retention });
        tx.set(reqPath, { status: 'reserved', fingerprint, leaseUntil: now + 90000, expiresAt: now + retention });
        return undefined;
      });

      if (existing) {
        const l = await this.store.get(existing);
        if (!l || l.expiresAt <= now) throw new ApiError(404, 'lesson_expired');
        return l;
      }

      try {
        signal?.throwIfAborted();
        await this.store.atomic(async tx => {
          const r = await tx.get(reqPath);
          tx.set(reqPath, { ...r, status: 'attempted', attemptedAt: this.now() });
        });
        const genInput: GenerationInput = {
          text: input.inputType === 'image' && input.text.trim() ? normalizeOcrInput(input.text) : text,
          standard: p.data.standard,
          language: p.data.language,
          action: input.action,
          inputType: input.inputType,
          imageBase64: image ? image.data.toString('base64') : undefined,
          imageMimeType: image ? 'image/jpeg' : undefined,
        };
        const rawContent =
          i.demo && this.provider instanceof RoutingEducationProvider
            ? await this.provider.generateDemo(genInput, signal)
            : await this.provider.generate(genInput, signal);
        const content = LessonContract.parse(rawContent);
        if (content.standard !== p.data.standard || content.language !== p.data.language) {
          throw new ApiError(503, 'invalid_provider_output');
        }
        signal?.throwIfAborted();
        const lesson = {
          id: lessonId,
          profileId: input.profileId,
          content,
          createdAt: now,
          expiresAt: now + retention,
          schemaVersion: 1,
          synthetic: !isLiveAi,
          model: modelTag,
          audioStatus: !i.demo && this.config.REMOTE_TTS_ENABLED ? 'pending' : 'native',
        };
        await this.store.atomic(async tx => {
          const parent = await tx.get(this.parentPath(i));
          const profile = await tx.get(p.path);
          if (parent?.disabled || profile?.deleted) throw new ApiError(403, 'access_revoked');
          tx.set(lessonPath, lesson);
          const r = { status: 'done', fingerprint, lessonPath, expiresAt: now + retention };
          tx.set(reqPath, r);
          tx.set(cachePath, r);
          tx.delete(leasePath);
        });
        return lesson;
      } catch (e) {
        await this.store.atomic(async tx => {
          const [r, pb, ub, global] = await Promise.all([reqPath, profileBucket, parentBucket, globalPath].map(k => tx.get(k)));
          tx.set(profileBucket, {
            ...pb,
            count: Math.max(0, (pb?.count ?? 1) - 1),
            images: Math.max(0, (pb?.images ?? 0) - (usesImageVision ? 1 : 0)),
          });
          tx.set(parentBucket, { ...ub, count: Math.max(0, (ub?.count ?? 1) - 1) });
          tx.set(globalPath, { ...global, count: Math.max(0, (global?.count ?? 1) - 1) });
          tx.set(reqPath, { ...r, status: 'failed' });
          tx.delete(leasePath);
        });
        throw e;
      }
    } finally {
      image?.data.fill(0);
    }
  }

  async narrateLesson(i: Identity, profileId: string, id: string, signal?: AbortSignal) {
    const l = await this.lesson(i, profileId, id);
    if (l.data.audioKey && this.audioStorage?.isConfigured()) {
      const url = await this.audioStorage.signedUrl(l.data.audioKey, l.data.expiresAt);
      return {
        source: 'remote',
        url,
        expiresAt: Math.min(this.now() + 300000, l.data.expiresAt),
        model: l.data.audioModel ?? this.config.ELEVENLABS_MODEL_ID,
        cached: true,
      };
    }
    if (i.demo || !this.config.REMOTE_TTS_ENABLED || !this.narration) {
      return { source: 'native', reason: 'remote_provider_disabled' };
    }
    if (!this.audioStorage?.isConfigured()) {
      return { source: 'native', reason: 'storage_unconfigured' };
    }

    const content = l.data.content as LessonContent;
    const creditsNeeded = Math.max(1, Math.min(5000, content.speechText.length));
    const now = this.now();
    const month = new Date(now).toISOString().slice(0, 7);
    const ttsBucket = `usage/${hash(`tts:${month}`)}`;

    if (this.config.MONTHLY_TTS_CREDIT_LIMIT > 0) {
      const reserved = await this.store.atomic(async tx => {
        const b = await tx.get(ttsBucket);
        const used = b?.credits ?? 0;
        if (used + creditsNeeded > this.config.MONTHLY_TTS_CREDIT_LIMIT) return false;
        tx.set(ttsBucket, { credits: used + creditsNeeded, expiresAt: now + 35 * DAY });
        return true;
      });
      if (!reserved) {
        return { source: 'native', reason: 'monthly_tts_budget_exhausted' };
      }
    }

    const result = await this.narration.narrate(content.speechText, content.language, signal, content.standard);
    if (result.source === 'native') {
      if (this.config.MONTHLY_TTS_CREDIT_LIMIT > 0) {
        await this.store.atomic(async tx => {
          const b = await tx.get(ttsBucket);
          tx.set(ttsBucket, { ...b, credits: Math.max(0, (b?.credits ?? creditsNeeded) - creditsNeeded) });
        });
      }
      return result;
    }

    const modelId = this.config.ELEVENLABS_MODEL_ID || 'eleven_v4_turbo';
    const tier = content.standard >= 5 ? 'senior' : 'young';
    const key = `lessons/${hash(i.uid)}/${id}-${tier}-${modelId}.mp3`;
    try {
      await this.audioStorage.upload(key, result.bytes, result.mime);
      await this.store.atomic(async tx => {
        const current = await tx.get(l.path);
        if (!current || current.expiresAt <= this.now()) throw new ApiError(404, 'lesson_expired');
        tx.set(l.path, { ...current, audioKey: key, audioStatus: 'remote', audioModel: modelId });
      });
      const url = await this.audioStorage.signedUrl(key, l.data.expiresAt);
      return {
        source: 'remote',
        url,
        expiresAt: Math.min(this.now() + 300000, l.data.expiresAt),
        model: modelId,
        cached: false,
      };
    } catch (err) {
      if (err instanceof ApiError && err.code === 'lesson_expired') throw err;
      return { source: 'native', reason: 'storage_upload_failed' };
    }
  }

  async lessons(i: Identity, profileId: string, cursor?: string) {
    const p = await this.profile(i, profileId);
    const now = this.now();
    const all = (await this.store.list(`${p.path}/lessons`))
      .map(l => l.data)
      .filter(l => l.expiresAt > now)
      .sort((a, b) => b.createdAt - a.createdAt || b.id.localeCompare(a.id));
    let offset = 0;
    if (cursor) {
      const idx = all.findIndex(l => l.id === cursor);
      if (idx < 0) throw new ApiError(422, 'invalid_cursor');
      offset = idx + 1;
    }
    const items = all.slice(offset, offset + 20);
    return { items, nextCursor: offset + 20 < all.length ? items.at(-1)?.id : null };
  }

  async lesson(i: Identity, profileId: string, id: string) {
    const p = await this.profile(i, profileId);
    if (!/^[\da-f-]{36}$/i.test(id)) throw new ApiError(404, 'lesson_not_found');
    const path = `${p.path}/lessons/${id}`;
    const l = await this.store.get(path);
    if (!l || l.expiresAt <= this.now()) throw new ApiError(404, 'lesson_not_found');
    return { path, data: l };
  }

  async quiz(i: Identity, profileId: string, id: string, body: unknown) {
    const l = await this.lesson(i, profileId, id);
    const answers = Result.parse(body).answers;
    const correct = scoreQuiz(l.data.content as LessonContent, answers);
    await this.store.atomic(async tx => {
      const current = await tx.get(l.path);
      if (!current || current.expiresAt <= this.now()) throw new ApiError(404, 'lesson_not_found');
      tx.set(l.path, { ...current, quizResult: { correct, total: 3, completedAt: this.now() } });
    });
    return { correct, total: 3 };
  }

  async progress(i: Identity, profileId: string) {
    await this.profile(i, profileId);
    const p = this.profilePath(i, profileId);
    const lessons = (await this.store.list(`${p}/lessons`)).map(x => x.data).filter(x => x.expiresAt > this.now());
    return {
      lessons: lessons.length,
      quizzes: lessons.filter(l => l.quizResult).length,
      correct: lessons.reduce((s, l) => s + (l.quizResult?.correct ?? 0), 0),
      questions: lessons.filter(l => l.quizResult).length * 3,
      subjects: lessons.reduce((acc: Doc, l) => ({ ...acc, [l.content.subject]: (acc[l.content.subject] ?? 0) + 1 }), {}),
      retentionDays: this.config.RETENTION_DAYS,
    };
  }

  async usage(i: Identity, profileId: string) {
    await this.profile(i, profileId);
    const day = new Date(this.now()).toISOString().slice(0, 10);
    const [pb, ub] = await Promise.all(
      [`${i.uid}:${profileId}:${day}`, `${i.uid}:${day}`].map(k => this.store.get(`usage/${hash(k)}`)),
    );
    return {
      remaining: Math.max(0, Math.min(this.config.DAILY_PROFILE_LIMIT - (pb?.count ?? 0), this.config.DAILY_PARENT_LIMIT - (ub?.count ?? 0))),
      imageRemaining: Math.max(0, this.config.DAILY_IMAGE_LIMIT - (pb?.images ?? 0)),
      resetsAt: Date.parse(`${day}T00:00:00Z`) + DAY,
    };
  }

  async deleteLesson(i: Identity, profileId: string, id: string) {
    const l = await this.lesson(i, profileId, id);
    const jobId = randomUUID();
    await this.store.atomic(async tx => {
      tx.delete(l.path);
      if (l.data.audioKey) {
        tx.set(`cleanupJobs/${jobId}`, { id: jobId, kind: 'audio', uid: i.uid, key: l.data.audioKey, status: 'pending', createdAt: this.now() });
      }
    });
    return { status: l.data.audioKey ? 'pending' : 'deleted', jobId: l.data.audioKey ? jobId : null };
  }

  async deleteProfile(i: Identity, id: string) {
    const p = await this.profile(i, id);
    const jobId = randomUUID();
    await this.store.atomic(async tx => {
      tx.set(p.path, { ...p.data, deleted: true });
      tx.set(`cleanupJobs/${jobId}`, { id: jobId, kind: 'profile', uid: i.uid, profileId: id, status: 'pending', createdAt: this.now() });
    });
    return { status: 'pending', jobId, accessRevoked: true };
  }

  async cleanLesson(path: string, data: Doc) {
    if (data.audioKey) await this.removeAudio(data.audioKey);
    await this.store.atomic(async tx => {
      tx.delete(path);
    });
  }

  async cleanProfile(uid: string, id: string) {
    const path = `parents/${uid}/profiles/${id}`;
    const lessons = await this.store.list(`${path}/lessons`);
    for (const l of lessons) await this.cleanLesson(l.path, l.data);
    await this.store.atomic(async tx => {
      const p = await tx.get(`parents/${uid}`);
      tx.delete(path);
      if (p) tx.set(`parents/${uid}`, { ...p, profileIds: (p.profileIds ?? []).filter((x: string) => x !== id) });
    });
  }

  async cleanup() {
    let deleted = 0;
    let failed = 0;
    for (const l of await this.store.expired(this.now(), 50)) {
      try {
        await this.cleanLesson(l.path, l.data);
        deleted++;
      } catch {
        failed++;
      }
    }
    for (const j of await this.store.jobs(20)) {
      try {
        const d = j.data;
        if (d.kind === 'audio') {
          await this.removeAudio(d.key);
        } else if (d.kind === 'profile') {
          await this.cleanProfile(d.uid, d.profileId);
        } else {
          for (const p of await this.store.list(`parents/${d.uid}/profiles`)) {
            await this.cleanProfile(d.uid, p.data.id);
          }
          await this.store.atomic(async tx => {
            tx.delete(`parents/${d.uid}`);
            tx.delete(`consents/${d.uid}`);
          });
          if (d.uid && !String(d.uid).startsWith('demo_')) {
            await this.removeAuthUser(String(d.uid));
          }
        }
        await this.store.atomic(async tx => {
          tx.set(j.path, {
            id: d.id,
            ownerHash: d.uid ? hash(d.uid) : 'internal',
            status: 'done',
            completedAt: this.now(),
            expiresAt: this.now() + DAY,
          });
        });
        deleted++;
      } catch {
        failed++;
      }
    }
    // Bounded pages; the scheduler may invoke again to drain backlog. No raw prompts exist.
    for (const collection of ['requests', 'usage', 'cleanupJobs', 'revocations']) {
      for (const d of await this.store.list(collection)) {
        if (d.data.expiresAt <= this.now()) {
          await this.store.atomic(async tx => {
            tx.delete(d.path);
          });
        }
      }
    }
    return { deleted, failed, more: (await this.store.expired(this.now(), 1)).length > 0 };
  }
}
