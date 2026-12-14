import { readFile } from 'node:fs/promises';
import { afterAll, beforeAll, describe, it } from 'vitest';
import { initializeTestEnvironment, assertFails, type RulesTestEnvironment } from '@firebase/rules-unit-testing';
import { doc, getDoc, setDoc } from 'firebase/firestore';
const enabled=Boolean(process.env.FIRESTORE_EMULATOR_HOST);
describe.skipIf(!enabled)('Firestore deny-by-default rules',()=>{
  let env:RulesTestEnvironment;
  beforeAll(async()=>{env=await initializeTestEnvironment({projectId:'demo-balmitra',firestore:{rules:await readFile('../infra/firestore.rules','utf8')}});});
  afterAll(async()=>{await env.cleanup();});
  it('denies anonymous reads and writes',async()=>{const db=env.unauthenticatedContext().firestore();await assertFails(getDoc(doc(db,'parents/a')));await assertFails(setDoc(doc(db,'consents/a'),{state:'verified'}));});
  it('denies authenticated owners direct access to protected data',async()=>{const db=env.authenticatedContext('a').firestore();for(const path of ['parents/a','parents/a/profiles/p','usage/a','consents/a','requests/a','cleanupJobs/a']){await assertFails(getDoc(doc(db,path)));await assertFails(setDoc(doc(db,path),{state:'verified'}));}});
});
