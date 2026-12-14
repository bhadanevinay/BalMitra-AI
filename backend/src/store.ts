import { readFile, mkdir, rename, writeFile } from 'node:fs/promises';
import { dirname } from 'node:path';
import { Firestore } from 'firebase-admin/firestore';
export type Doc = Record<string, any>;
export interface Transaction { get(path: string): Promise<Doc | undefined>; set(path: string, doc: Doc): void; delete(path: string): void; }
export interface Store { get(path: string): Promise<Doc | undefined>; atomic<T>(fn: (tx: Transaction) => Promise<T>): Promise<T>; list(collection: string): Promise<{path:string;data:Doc}[]>; expired(now: number, limit: number): Promise<{path:string;data:Doc}[]>; jobs(limit: number): Promise<{path:string;data:Doc}[]>; }
// Local synthetic data only. A serialized durable atomic store survives Render restarts only
// if the file survives; Render's ephemeral disk is explicitly NOT used for production.
export class DemoStore implements Store {
  private docs: Record<string, Doc> = {}; private tail: Promise<unknown> = Promise.resolve();
  constructor(private filename?: string) {}
  async init() { if (this.filename) { try { this.docs = JSON.parse(await readFile(this.filename, 'utf8')); } catch (e: any) { if (e.code !== 'ENOENT') throw e; } } return this; }
  async get(path: string) { await this.tail; return structuredClone(this.docs[path]); }
  atomic<T>(fn: (tx: Transaction) => Promise<T>): Promise<T> {
    const run = this.tail.then(async () => {
      const snapshot = structuredClone(this.docs);
      const result = await fn({ get: async p => structuredClone(snapshot[p]), set: (p,d) => { snapshot[p] = structuredClone(d); }, delete: p => { delete snapshot[p]; } });
      if (this.filename) { await mkdir(dirname(this.filename), {recursive:true}); await writeFile(`${this.filename}.tmp`, JSON.stringify(snapshot), {mode:0o600}); await rename(`${this.filename}.tmp`, this.filename); }
      this.docs = snapshot; return result;
    });
    this.tail = run.catch(() => undefined); return run;
  }
  async list(collection: string) { await this.tail; return Object.entries(this.docs).filter(([p]) => p.startsWith(`${collection}/`) && p.split('/').length === collection.split('/').length + 1).map(([path,data]) => ({path,data:structuredClone(data)})); }
  async expired(now: number, limit: number) { await this.tail; return Object.entries(this.docs).filter(([p,d]) => p.includes('/lessons/') && d.expiresAt <= now).sort((a,b)=>a[1].expiresAt-b[1].expiresAt).slice(0,limit).map(([path,data])=>({path,data:structuredClone(data)})); }
  async jobs(limit:number) { return (await this.list('cleanupJobs')).filter(x => x.data.status !== 'done').slice(0,limit); }
}
export class FirestoreStore implements Store {
  constructor(private db: Firestore) {}
  async get(path: string) { return (await this.db.doc(path).get()).data(); }
  async atomic<T>(fn: (tx: Transaction) => Promise<T>) {
    return this.db.runTransaction(async t => {
      const writes: (()=>void)[] = [];
      const result = await fn({ get: async p => (await t.get(this.db.doc(p))).data(), set: (p,d) => { writes.push(()=>{t.set(this.db.doc(p),d);}); }, delete: p => {writes.push(()=>{t.delete(this.db.doc(p));});} });
      writes.forEach(w=>w()); return result;
    });
  }
  async list(collection:string) { const s=await this.db.collection(collection).limit(200).get(); return s.docs.map(d=>({path:d.ref.path,data:d.data()})); }
  async expired(now:number,limit:number) { const s=await this.db.collectionGroup('lessons').where('expiresAt','<=',now).orderBy('expiresAt').limit(limit).get(); return s.docs.map(d=>({path:d.ref.path,data:d.data()})); }
  async jobs(limit:number) { const s=await this.db.collection('cleanupJobs').where('status','==','pending').limit(limit).get(); return s.docs.map(d=>({path:d.ref.path,data:d.data()})); }
}
