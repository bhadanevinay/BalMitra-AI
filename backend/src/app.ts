import express, { type Request, type Response, type NextFunction } from 'express';
import helmet from 'helmet';
import multer from 'multer';
import { createHmac, randomUUID, timingSafeEqual } from 'node:crypto';
import { ZodError } from 'zod';
import type { Config } from './config.js';
import { ApiError } from './contracts.js';
import { LearningService, hash, type Identity } from './service.js';
import { sanitizeImage, type PrivateAudioStorage } from './providers.js';

type VerifyToken = (token: string) => Promise<{ uid: string; auth_time?: number }>;
const sign = (data: string, secret: string) => createHmac('sha256', secret).update(data).digest('base64url');
function same(a: string, b: string) {
  const aa = Buffer.from(a);
  const bb = Buffer.from(b);
  return aa.length === bb.length && timingSafeEqual(aa, bb);
}

export function createApp(config: Config, service: LearningService, verify: VerifyToken, audio?: PrivateAudioStorage) {
  const app = express();
  app.set('trust proxy', 1);
  app.disable('x-powered-by');
  app.use(helmet());
  app.use(express.json({ limit: '256kb' }));
  app.use((_req, res, next) => {
    res.locals.requestId = randomUUID();
    res.setHeader('x-request-id', res.locals.requestId);
    res.setHeader('cache-control', 'no-store');
    next();
  });

  app.get('/health', (_req, res) => {
    res.json({ status: 'ok' });
  });

  app.get('/v1/config', (_req, res) => {
    res.json({
      demoMode: config.DEMO_MODE,
      productionOnboarding: true,
      consentRequired: false,
      aiEnabled: config.AI_PROVIDER_ENABLED,
      aiModel: config.AI_PROVIDER_ENABLED ? config.GROQ_MODEL_ID : null,
      ocrModel: config.AI_PROVIDER_ENABLED ? config.GEMINI_MODEL_ID : null,
      remoteTtsEnabled: config.REMOTE_TTS_ENABLED,
      ttsModel: config.REMOTE_TTS_ENABLED ? config.ELEVENLABS_MODEL_ID : null,
      limits: {
        dailyLessons: config.DAILY_PROFILE_LIMIT,
        dailyImages: config.DAILY_IMAGE_LIMIT,
        parentDailyLessons: config.DAILY_PARENT_LIMIT,
        profiles: config.MAX_PROFILES,
        retentionDays: config.RETENTION_DAYS,
        textCharacters: 500,
        voiceSeconds: 30,
        imageBytes: 2097152,
      },
      serverTime: service.now(),
    });
  });

  app.post('/v1/demo/session', (_req, res) => {
    if (!config.DEMO_MODE) throw new ApiError(404, 'not_found');
    const data = Buffer.from(JSON.stringify({ uid: `demo_${randomUUID()}`, exp: service.now() + 86400000 })).toString('base64url');
    res.status(201).json({ token: `demo.${data}.${sign(data, config.DEMO_SESSION_SECRET)}`, syntheticOnly: true });
  });

  app.use('/v1', async (req, res, next) => {
    try {
      const token = req.headers.authorization?.match(/^Bearer (.+)$/)?.[1];
      if (!token) throw new ApiError(401, 'authentication_required');
      let identity: Identity;
      if (token.startsWith('demo.')) {
        if (!config.DEMO_MODE) throw new ApiError(401, 'invalid_token');
        const [, data, signature] = token.split('.');
        if (!data || !signature || !same(sign(data, config.DEMO_SESSION_SECRET), signature)) throw new ApiError(401, 'invalid_token');
        let d: { exp: number; uid: string };
        try {
          d = JSON.parse(Buffer.from(data, 'base64url').toString());
        } catch {
          throw new ApiError(401, 'invalid_token');
        }
        if (d.exp <= service.now() || !/^demo_[\da-f-]{36}$/.test(d.uid)) throw new ApiError(401, 'invalid_token');
        identity = { uid: d.uid, demo: true, authTime: service.now() / 1000 };
      } else {
        try {
          const d = await verify(token);
          if (d.uid.startsWith('demo_')) throw new Error('namespace');
          identity = { uid: d.uid, demo: false, authTime: d.auth_time ?? 0 };
        } catch {
          throw new ApiError(401, 'invalid_token');
        }
      }
      res.locals.identity = identity;
      next();
    } catch (e) {
      next(e);
    }
  });

  const i = (res: Response) => res.locals.identity as Identity;
  const profile = (req: Request) => String(req.query.profileId ?? '');

  app.get('/v1/consent', async (_q, r) => {
    r.json(await service.consent(i(r)));
  });

  app.get('/v1/deletion-status/:id', async (q, r) => {
    if (!/^[\da-f-]{36}$/i.test(String(q.params.id))) throw new ApiError(404, 'not_found');
    const job = await service.store.get(`cleanupJobs/${String(q.params.id)}`);
    if (!job || (job.uid ? job.uid !== i(r).uid : job.ownerHash !== hash(i(r).uid))) throw new ApiError(404, 'not_found');
    r.json({ status: job.status });
  });

  app.post('/v1/consent/start', async (_q, r) => {
    r.json(await service.startConsent(i(r)));
  });

  app.post('/v1/consent/verify', async (_q, r) => {
    r.json(await service.verifyConsent(i(r)));
  });

  app.post('/v1/consent/withdraw', async (_q, r) => {
    r.status(202).json(await service.withdraw(i(r)));
  });

  app.get('/v1/profiles', async (_q, r) => {
    r.json({ items: await service.profiles(i(r)) });
  });

  app.post('/v1/profiles', async (q, r) => {
    r.status(201).json(await service.createProfile(i(r), q.body));
  });

  app.patch('/v1/profiles/:id', async (q, r) => {
    r.json(await service.patchProfile(i(r), String(q.params.id), q.body));
  });

  app.delete('/v1/profiles/:id', async (q, r) => {
    r.status(202).json(await service.deleteProfile(i(r), String(q.params.id)));
  });

  const upload = multer({ storage: multer.memoryStorage(), limits: { fileSize: 2097152, files: 1, fields: 5, parts: 6 } });

  app.post(
    '/v1/lessons',
    async (q, r, next) => {
      try {
        await service.allowed(i(r));
        next();
      } catch (e) {
        next(e);
      }
    },
    upload.single('image'),
    async (q, r) => {
      const controller = new AbortController();
      r.on('close', () => {
        if (!r.writableEnded) controller.abort();
      });
      let sanitizedImage: { data: Buffer; hash: string } | undefined;
      if (q.file) {
        const clean = await sanitizeImage(q.file.buffer);
        q.file.buffer.fill(0);
        if (i(r).demo) {
          clean.data.fill(0);
          q.body = { profileId: q.body.profileId, text: q.body.topicKey ?? q.body.text ?? '', inputType: 'image', synthetic: true };
        } else {
          sanitizedImage = { data: clean.data, hash: hash(clean.data.toString('base64')) };
          q.body = {
            profileId: q.body.profileId,
            text: typeof q.body.text === 'string' ? q.body.text : typeof q.body.topicKey === 'string' ? q.body.topicKey : '',
            inputType: 'image',
            action: q.body.action || 'explain',
          };
        }
      }
      const result = await service.generate(i(r), q.body, String(q.headers['idempotency-key'] ?? ''), controller.signal, sanitizedImage);
      r.status(201).json(result);
    },
  );

  app.get('/v1/lessons', async (q, r) => {
    r.json(await service.lessons(i(r), profile(q), q.query.cursor ? String(q.query.cursor) : undefined));
  });

  app.get('/v1/lessons/:id', async (q, r) => {
    r.json((await service.lesson(i(r), profile(q), String(q.params.id))).data);
  });

  app.delete('/v1/lessons/:id', async (q, r) => {
    r.json(await service.deleteLesson(i(r), profile(q), String(q.params.id)));
  });

  app.post('/v1/lessons/:id/quiz-result', async (q, r) => {
    r.json(await service.quiz(i(r), profile(q), String(q.params.id), q.body));
  });

  app.post('/v1/lessons/:id/narration', async (q, r) => {
    const controller = new AbortController();
    r.on('close', () => {
      if (!r.writableEnded) controller.abort();
    });
    r.json(await service.narrateLesson(i(r), profile(q), String(q.params.id), controller.signal));
  });

  app.get('/v1/lessons/:id/audio-url', async (q, r) => {
    const l = await service.lesson(i(r), profile(q), String(q.params.id));
    if (!audio?.isConfigured() || !l.data.audioKey) throw new ApiError(404, 'audio_unavailable');
    r.json({ url: await audio.signedUrl(l.data.audioKey, l.data.expiresAt), expiresAt: Math.min(service.now() + 300000, l.data.expiresAt) });
  });

  app.get('/v1/progress', async (q, r) => {
    r.json(await service.progress(i(r), profile(q)));
  });

  app.get('/v1/usage', async (q, r) => {
    r.json(await service.usage(i(r), profile(q)));
  });

  app.delete('/v1/account', async (_q, r) => {
    r.status(202).json(await service.withdraw(i(r)));
  });

  app.post('/internal/cleanup', async (q, r) => {
    if (config.CLEANUP_SECRET.length < 32 || !same(q.headers.authorization ?? '', `Bearer ${config.CLEANUP_SECRET}`)) {
      throw new ApiError(401, 'scheduler_authentication_required');
    }
    r.json(await service.cleanup());
  });

  app.use((_q, _r, next) => next(new ApiError(404, 'not_found')));

  app.use((error: unknown, _q: Request, r: Response, _next: NextFunction) => {
    let e = error instanceof ApiError ? error : new ApiError(503, 'service_unavailable', true);
    if (error instanceof ZodError) e = new ApiError(422, 'invalid_request');
    if (error instanceof multer.MulterError) e = new ApiError(error.code === 'LIMIT_FILE_SIZE' ? 413 : 422, 'invalid_image_upload');
    if (error instanceof SyntaxError) e = new ApiError(422, 'invalid_json');
    if ((error as { type?: string })?.type === 'entity.too.large') e = new ApiError(413, 'request_too_large');
    if (e.retryAfter) r.setHeader('retry-after', String(e.retryAfter));
    r.status(e.status).json({ error: { code: e.code, messageKey: `errors.${e.code}`, retryable: e.retryable, requestId: r.locals.requestId ?? randomUUID() } });
  });

  return app;
}
