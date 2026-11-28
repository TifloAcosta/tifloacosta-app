// Scheduler only. No public routes and no access to Drive or KV.
import {cron,validSlot} from '../scripts/cinema-index-schedule.mjs';
export function createScheduler(fetcher=fetch,now=()=>Date.now()){
  return {
    async fetch(){return new Response(null,{status:404});},
    async scheduled(controller,env){
      const slot=new Date(controller.scheduledTime).toISOString();
      let inputs;
      if(env.CINEMA_PROBE_SLOT){
        // A date-bound temporary cron can only dispatch the non-publishing probe.
        const date=new Date(controller.scheduledTime);
        const probeCron=[date.getUTCMinutes(),date.getUTCHours(),date.getUTCDate(),date.getUTCMonth()+1,'*'].join(' ');
        if(env.CINEMA_SCHEDULE_ENABLED==='yes'||slot!==env.CINEMA_PROBE_SLOT||
           controller.cron!==probeCron||date.getUTCSeconds()!==0||date.getUTCMilliseconds()!==0||
           now()<date.getTime()||now()-date.getTime()>15*60000)throw Error('Invalid or expired probe slot');
        inputs={mode:'probe'};
      }else{
        if(controller.cron!==cron||env.CINEMA_SCHEDULE_ENABLED!=='yes')throw Error('Scheduler disabled or unexpected trigger');
        if(!validSlot(slot,now()))throw Error('Invalid scheduled slot');
        inputs={mode:'scheduled',slot};
      }
      if(!env.CINEMA_GITHUB_DISPATCH_TOKEN)throw Error('Missing dedicated dispatch credential');
      const response=await fetcher('https://api.github.com/repos/TifloAcosta/tifloacosta-app/actions/workflows/433943308/dispatches',{
        method:'POST',redirect:'error',headers:{Authorization:'Bearer '+env.CINEMA_GITHUB_DISPATCH_TOKEN,Accept:'application/vnd.github+json','X-GitHub-Api-Version':'2026-03-10','Content-Type':'application/json'},
        body:JSON.stringify({ref:'development/next-public-1.6-500200-20261121',inputs}),
        signal:AbortSignal.timeout(20000)
      });
      if(![200,204].includes(response.status))throw Error('Scheduled dispatch refused: HTTP '+response.status);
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
