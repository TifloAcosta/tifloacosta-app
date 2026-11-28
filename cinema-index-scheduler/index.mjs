// Scheduler only. No public routes and no access to Drive or KV.
import {cron,validSlot} from '../scripts/cinema-index-schedule.mjs';
export function createScheduler(fetcher=fetch,now=()=>Date.now()){
  return {
    async fetch(){return new Response(null,{status:404});},
    async scheduled(controller,env){
      const eventTime=controller.scheduledTime;
      // Use the cron minute for slot checks even if Cloudflare delivers a sub-minute timestamp.
      const slotTime=Math.floor(eventTime/60000)*60000;
      const slot=new Date(slotTime).toISOString();
      let inputs;
      console.log(JSON.stringify({schedulerInvocation:true,cron:controller.cron,slot,scheduledTime:new Date(eventTime).toISOString()}));
      if(env.CINEMA_PROBE_WINDOW_START){
        // Three eligible slots in a finite 15-minute window. Never publishes.
        const start=Date.parse(env.CINEMA_PROBE_WINDOW_START);
        const step=5*60000, current=now();
        if(env.CINEMA_SCHEDULE_ENABLED==='yes'||env.CINEMA_PROBE_SLOT||
           !Number.isFinite(start)||new Date(start).toISOString()!==env.CINEMA_PROBE_WINDOW_START||
           start%step!==0||controller.cron!=='*/5 * * * *')throw Error('Invalid probe window configuration');
        if(slotTime%step!==0||slotTime<start||slotTime>=start+3*step||
           current<eventTime||current-eventTime>15*60000||current>=start+6*step){
          console.log(JSON.stringify({probeSkipped:true,slot}));
          return;
        }
        inputs={mode:'probe'};
      }else if(env.CINEMA_PROBE_SLOT){
        // A date-bound temporary cron can only dispatch the non-publishing probe.
        const date=new Date(controller.scheduledTime);
        const probeCron=[date.getUTCMinutes(),date.getUTCHours(),date.getUTCDate(),date.getUTCMonth()+1,'*'].join(' ');
        if(env.CINEMA_SCHEDULE_ENABLED==='yes'||slot!==env.CINEMA_PROBE_SLOT||
           controller.cron!==probeCron||date.getUTCSeconds()!==0||date.getUTCMilliseconds()!==0||
           now()<date.getTime()||now()-date.getTime()>15*60000)throw Error('Invalid or expired probe slot');
        inputs={mode:'probe'};
      }else{
        if(controller.cron!==cron||env.CINEMA_SCHEDULE_ENABLED!=='yes')throw Error('Scheduler disabled or unexpected trigger');
        const current=now();
        if(eventTime>current||!validSlot(slot,current))throw Error('Invalid scheduled slot');
        inputs={mode:'scheduled',slot};
      }
      if(!env.CINEMA_GITHUB_DISPATCH_TOKEN)throw Error('Missing dedicated dispatch credential');
      const response=await fetcher('https://api.github.com/repos/TifloAcosta/tifloacosta-app/actions/workflows/433943308/dispatches',{
        method:'POST',redirect:'manual',headers:{Authorization:'Bearer '+env.CINEMA_GITHUB_DISPATCH_TOKEN,Accept:'application/vnd.github+json','User-Agent':'TifloAcosta-Cinema-Scheduler','X-GitHub-Api-Version':'2026-03-10','Content-Type':'application/json'},
        body:JSON.stringify({ref:'development/next-public-1.6-500200-20261121',inputs}),
        signal:AbortSignal.timeout(20000)
      });
      if(![200,204].includes(response.status)){
        // Classify known failures without retaining arbitrary upstream text or headers.
        const detail=await response.json().catch(()=>null);
        const message=typeof detail?.message==='string'?detail.message:'';
        const knownReasons=[
          [/user.agent/i,'user-agent'],
          [/resource not accessible/i,'permission'],
          [/rate limit/i,'rate-limit'],
          [/bad credentials/i,'credential']
        ];
        const reason=knownReasons.find(([pattern])=>pattern.test(message))?.[1]??'unclassified';
        throw Error('Scheduled dispatch refused: HTTP '+response.status+' ('+reason+')');
      }
      let runID=null;
      if(response.status===200){
        const result=await response.json();
        if(Number.isSafeInteger(result.workflow_run_id))runID=result.workflow_run_id;
      }else await response.body?.cancel();
      console.log(JSON.stringify({dispatch:true,mode:inputs.mode,status:response.status,runID,slot}));
    }
  };
}
export default createScheduler();
