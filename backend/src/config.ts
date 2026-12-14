import { z } from 'zod';

const boolean = z.enum(['true', 'false']).default('false').transform(v => v === 'true');

export const Env = z.object({
  PORT: z.coerce.number().int().min(1).max(65535).default(8080),
  DEMO_MODE: boolean,
  FIREBASE_PROJECT_ID: z.string().default(''),
  FIREBASE_SERVICE_ACCOUNT_JSON: z.string().default(''),
  GEMINI_API_KEY: z.string().default(''),
  GEMINI_MODEL_ID: z.string().default('gemini-3.5-flash-lite').transform(v => v.trim() || 'gemini-3.5-flash-lite'),
  GROQ_API_KEY: z.string().default(''),
  GROQ_MODEL_ID: z.string().default('qwen/qwen3.8-27b').transform(v => v.trim() || 'qwen/qwen3.8-27b'),
  ELEVENLABS_API_KEY: z.string().default(''),
  ELEVENLABS_MODEL_ID: z.string().default('eleven_v4_turbo').transform(v => v.trim() || 'eleven_v4_turbo'),
  ELEVENLABS_VOICE_ID: z.string().default('bA58y3FqVI6b6gTNh0oT').transform(v => v.trim() || 'bA58y3FqVI6b6gTNh0oT'),
  ELEVENLABS_SENIOR_VOICE_ID: z.string().default('M6rdFwGNLxhjBOiFNV6y').transform(v => v.trim() || 'M6rdFwGNLxhjBOiFNV6y'),
  ELEVENLABS_FALLBACK_VOICE_ID: z.string().default('EXAVITQu4vr4xnSDxMaL').transform(v => v.trim()),
  ELEVENLABS_SENIOR_FALLBACK_VOICE_ID: z.string().default('JBFqnCBsd6RMkjVDRZzb').transform(v => v.trim()),
  SUPABASE_URL: z.string().default(''),
  SUPABASE_SERVICE_ROLE_KEY: z.string().default(''),
  SUPABASE_AUDIO_BUCKET: z.string().default('lesson-audio').transform(v => v.trim() || 'lesson-audio'),
  CLEANUP_SECRET: z.string().default(''),
  DEMO_SESSION_SECRET: z.string().default(''),
  AI_PROVIDER_ENABLED: boolean,
  REMOTE_TTS_ENABLED: boolean,
  DAILY_GLOBAL_AI_LIMIT: z.coerce.number().int().nonnegative().default(200),
  DAILY_PROFILE_LIMIT: z.coerce.number().int().positive().default(25),
  DAILY_PARENT_LIMIT: z.coerce.number().int().positive().default(50),
  DAILY_IMAGE_LIMIT: z.coerce.number().int().positive().default(15),
  MONTHLY_TTS_CREDIT_LIMIT: z.coerce.number().int().nonnegative().default(100000),
  RETENTION_DAYS: z.coerce.number().int().min(1).max(365).default(15),
  MAX_PROFILES: z.coerce.number().int().min(1).max(3).default(3),
  DEMO_DATA_PATH: z.string().default('./data/demo.json'),
});

export type Config = z.infer<typeof Env>;

export function loadConfig(env = process.env): Config {
  const config = Env.parse(env);
  if (config.DEMO_MODE && config.DEMO_SESSION_SECRET.length < 32) {
    throw new Error('DEMO_SESSION_SECRET must be >=32 characters when DEMO_MODE=true.');
  }
  if (config.AI_PROVIDER_ENABLED && !config.GROQ_API_KEY) {
    throw new Error('GROQ_API_KEY is required when AI_PROVIDER_ENABLED=true.');
  }
  if (config.AI_PROVIDER_ENABLED && !config.GEMINI_API_KEY) {
    throw new Error('GEMINI_API_KEY is required for image OCR when AI_PROVIDER_ENABLED=true.');
  }
  if (config.REMOTE_TTS_ENABLED && !config.ELEVENLABS_API_KEY) {
    throw new Error('ELEVENLABS_API_KEY is required when REMOTE_TTS_ENABLED=true.');
  }
  return config;
}
