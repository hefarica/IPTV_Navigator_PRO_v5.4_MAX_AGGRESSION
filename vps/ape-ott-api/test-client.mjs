import assert from 'node:assert/strict';
import {AtomicGate} from './ape-ott-client.mjs';
const g=new AtomicGate();const p0=g.select('P0');const p1=g.select('P1');assert.equal(g.commit(p0,true),false);assert.equal(g.commit(p1,false),false);const retry=g.retry(p1);assert.equal(g.commit(p1,true),false);assert.equal(g.commit(retry,true),true);assert.equal(g.commit(retry,true),false);const p2=g.select('P2');g.stop();assert.equal(g.commit(p2,true),false);console.log('PASS: atomic gate selection, retry, stale callback, presentable frame, commit-once, stop');
