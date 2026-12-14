import { cert, initializeApp } from 'firebase-admin/app';
import { getAuth } from 'firebase-admin/auth';
import { getFirestore } from 'firebase-admin/firestore';
import { loadConfig } from './config.js';
import { DemoStore, FirestoreStore } from './store.js';
import {
  CuratedDemoProvider,
  ElevenLabsAdapter,
  GeminiOcrAdapter,
  GroqLessonProvider,
  PrivateAudioStorage,
  RoutingEducationProvider,
} from './providers.js';
import { LearningService } from './service.js';
import { createApp } from './app.js';

const config = loadConfig();
if (!config.DEMO_MODE && (!config.FIREBASE_PROJECT_ID || !config.FIREBASE_SERVICE_ACCOUNT_JSON)) {
  throw new Error('Missing Firebase server configuration. Set FIREBASE_PROJECT_ID and FIREBASE_SERVICE_ACCOUNT_JSON or enable DEMO_MODE.');
}
if (config.FIREBASE_SERVICE_ACCOUNT_JSON) {
  initializeApp({ credential: cert(JSON.parse(config.FIREBASE_SERVICE_ACCOUNT_JSON)), projectId: config.FIREBASE_PROJECT_ID });
}

const useFirestore = Boolean(config.FIREBASE_SERVICE_ACCOUNT_JSON) && !config.DEMO_MODE;
const store = useFirestore ? new FirestoreStore(getFirestore()) : await new DemoStore(config.DEMO_DATA_PATH).init();
const audio = new PrivateAudioStorage(config);
const demoProvider = await CuratedDemoProvider.load();
const provider = config.AI_PROVIDER_ENABLED
  ? new RoutingEducationProvider(demoProvider, new GroqLessonProvider(config, new GeminiOcrAdapter(config)))
  : demoProvider;
const narration = new ElevenLabsAdapter(config);
const removeAuthUser = config.FIREBASE_SERVICE_ACCOUNT_JSON
  ? async (uid: string) => {
      try {
        await getAuth().deleteUser(uid);
      } catch (e: any) {
        if (e?.code !== 'auth/user-not-found') throw e;
      }
    }
  : async () => {};

const service = new LearningService(
  store,
  config,
  provider,
  Date.now,
  async key => {
    if (audio.isConfigured()) await audio.delete(key);
  },
  narration,
  audio,
  removeAuthUser,
);

const app = createApp(config, service, token => getAuth().verifyIdToken(token, true), audio);
const server = app.listen(config.PORT, '0.0.0.0', () =>
  process.stdout.write(
    `BalMitra listening on ${config.PORT}; mode=${useFirestore ? 'production-firestore' : 'demo-json'}; ai=${config.AI_PROVIDER_ENABLED ? `${config.GROQ_MODEL_ID}+ocr:${config.GEMINI_MODEL_ID}` : 'curated'}; tts=${config.REMOTE_TTS_ENABLED ? config.ELEVENLABS_MODEL_ID : 'native'}\n`,
  ),
);
server.requestTimeout = 90000;
server.headersTimeout = 15000;
process.on('SIGTERM', () => server.close());
