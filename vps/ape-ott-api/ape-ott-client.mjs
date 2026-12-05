// Optional adapter for an authorized APE player; not a hook into OTT Navigator.
// No secrets on disk, no tracking, no automatic media/codec/profile changes.
export class AtomicGate {
  constructor() { this.generation = 0; this.attempt = 0; this.pending = null; }
  select(profileId) {
    this.generation++; this.attempt = 0;
    this.pending = {generation: this.generation, attempt: ++this.attempt, profileId};
    return {...this.pending};
  }
  matches(t) { const p=this.pending; return !!p && t.generation===p.generation && t.attempt===p.attempt && t.profileId===p.profileId; }
  // Adapter must release the old authorized media loader before beginning a retry.
  retry(t) { if (!this.matches(t)) return null; this.pending={...t,attempt:++this.attempt};return {...this.pending}; }
  commit(t, presentable) { if (!presentable || !this.matches(t)) return false; this.pending=null;return true; }
  stop() { this.generation++;this.pending=null; }
}
export class LiveAdvisor {
  constructor({endpoint, fetchImpl=globalThis.fetch, timeoutMs=1800}) {
    const u=new URL(endpoint);
    if (u.protocol!=='https:' || u.username || u.password || u.search || u.hash || !/\/ape\/ott\/telemetry\/[A-Za-z0-9_-]{32,128}$/.test(u.pathname)) throw new Error('Expected private HTTPS telemetry endpoint');
    this.url=u.href; this.fetch=fetchImpl;this.timeout=timeoutMs;this.sessionId=globalThis.crypto.randomUUID();this.seq=0;this.busy=false;this.last=null;
  }
  // Measured download bytes/time, actual source bitrate, buffer and renderer metrics only.
  // Do not await on the playback thread; stale generations are discarded by the caller.
  async sample(generation, profileId, measured) {
    if(this.busy)return null;
    this.busy=true; const seq=++this.seq; const ctl=new AbortController();
    const timer=setTimeout(()=>ctl.abort(),this.timeout);
    try {
      const keys=['download_bytes','download_ms','source_bitrate_mbps','buffer_s','render_p95_ms','presented_fps'];
      const body={session_id:this.sessionId,profile_id:profileId,generation,seq};
      for(const k of keys){const v=measured[k];if(v===null&&['render_p95_ms','presented_fps'].includes(k)){body[k]=null;continue;}if(typeof v!=='number'||!Number.isFinite(v))return null;body[k]=v;}
      const r=await this.fetch(this.url,{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(body),redirect:'error',cache:'no-store',signal:ctl.signal});
      if(!r.ok)return null;
      const advice=await r.json();
      if(advice.session_id!==this.sessionId||advice.generation!==generation||advice.seq!==seq||advice.profile_id!==profileId||advice.advisory_only!==true||advice.source_profile_change!==false)return null;
      return advice;
    } catch { return null; } finally {clearTimeout(timer);this.busy=false;}
  }
}

// Passive bridge: attach to the existing Hls.js loader. The caller supplies Hls.Events.FRAG_LOADED,
// an immutable selection ticket, and an isCurrent predicate tied to the active loader.
// No new media requests are made, and no playback property is changed here.
export function bindHlsTelemetry({hls, fragmentLoadedEvent, video, advisor, ticket, isCurrent, onAdvice, getRenderP95Ms=()=>null}) {
  let stopped=false, frameHandle=null, frame=null, fps=null;
  const onFrame=(now,metadata)=>{
    if(stopped)return;
    if(frame && now-frame.now>=500){
      const n=metadata.presentedFrames-frame.count, elapsed=now-frame.now;
      fps=!video.paused&&n>0&&elapsed>0?1000*n/elapsed:null;
      frame={now,count:metadata.presentedFrames};
    }else if(!frame)frame={now,count:metadata.presentedFrames};
    frameHandle=video.requestVideoFrameCallback(onFrame);
  };
  if(typeof video.requestVideoFrameCallback==='function')frameHandle=video.requestVideoFrameCallback(onFrame);
  const onFragment=(_event,data)=>{
    if(stopped||!isCurrent(ticket)||!data?.frag||data.frag.type!=='main')return;
    const stats=data.stats??data.frag.stats, seconds=data.frag.duration;
    const bytes=stats?.loaded, ms=stats?.loading?.end-stats?.loading?.start;
    if(!Number.isFinite(bytes)||bytes<=0||!Number.isFinite(ms)||ms<=0||!Number.isFinite(seconds)||seconds<=0)return;
    let ahead=0;const t=video.currentTime;
    for(let i=0;i<video.buffered.length;i++){if(t>=video.buffered.start(i)&&t<=video.buffered.end(i)){ahead=video.buffered.end(i)-t;break;}}
    const rendered=getRenderP95Ms(); // Must come from real renderer instrumentation, not assumed.
    const measured={download_bytes:bytes,download_ms:ms,source_bitrate_mbps:bytes*8/(seconds*1e6),buffer_s:ahead,render_p95_ms:Number.isFinite(rendered)?rendered:null,presented_fps:Number.isFinite(fps)&&fps>=1&&fps<=240?fps:null};
    // Do not wait on playback: drop a busy sample and ignore advice from a retired loader.
    void advisor.sample(ticket.generation,ticket.profileId,measured).then(a=>{if(a&&!stopped&&isCurrent(ticket))onAdvice(a);}).catch(()=>{});
  };
  hls.on(fragmentLoadedEvent,onFragment);
  return ()=>{stopped=true;hls.off(fragmentLoadedEvent,onFragment);if(frameHandle!==null&&typeof video.cancelVideoFrameCallback==='function')video.cancelVideoFrameCallback(frameHandle);};
}
