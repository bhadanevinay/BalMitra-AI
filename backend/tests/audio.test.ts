import { afterEach, describe, expect, it, vi } from 'vitest';
import { Env } from '../src/config.js';
import { PrivateAudioStorage } from '../src/providers.js';
const config=Env.parse({SUPABASE_URL:'https://synthetic-storage.example',SUPABASE_SERVICE_ROLE_KEY:'unit-test-placeholder'});
afterEach(()=>vi.unstubAllGlobals());
describe('private audio URLs (mock transport only)',()=>{
  it('constructs the storage API path and caps signing lifetime',async()=>{const fetchMock=vi.fn().mockResolvedValue(new Response(JSON.stringify({signedURL:'/object/sign/lesson-audio/opaque.mp3?token=synthetic'}),{status:200}));vi.stubGlobal('fetch',fetchMock);const url=await new PrivateAudioStorage(config).signedUrl('opaque.mp3',Date.now()+1000000);expect(url).toBe('https://synthetic-storage.example/storage/v1/object/sign/lesson-audio/opaque.mp3?token=synthetic');expect(JSON.parse(fetchMock.mock.calls[0][1].body).expiresIn).toBe(300);});
  it('never signs an expired lesson',async()=>{const fetchMock=vi.fn();vi.stubGlobal('fetch',fetchMock);await expect(new PrivateAudioStorage(config).signedUrl('opaque.mp3',Date.now()-1)).rejects.toMatchObject({status:404});expect(fetchMock).not.toHaveBeenCalled();});
  it('rejects a URL on another origin',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValue(new Response(JSON.stringify({signedURL:'https://other.example/audio.mp3'}),{status:200})));await expect(new PrivateAudioStorage(config).signedUrl('opaque.mp3',Date.now()+10000)).rejects.toMatchObject({status:503});});
  it('falls back safely on upstream signing errors',async()=>{vi.stubGlobal('fetch',vi.fn().mockResolvedValue(new Response('',{status:429})));await expect(new PrivateAudioStorage(config).signedUrl('opaque.mp3',Date.now()+10000)).rejects.toMatchObject({status:503,retryable:true});});
});
