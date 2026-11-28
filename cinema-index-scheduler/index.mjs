// Scheduler only. No public routes and no access to Drive or KV.
import {cron,validSlot} from '../scripts/cinema-index-schedule.mjs';
export function createScheduler(fetcher=fetch,now=()=>Date.now()){
  return {
    async fetch(){return new Response(null,{status:404});},
    async scheduled(controller,env){
      if(controller.cron!==cron||env.CINEMA_SCHEDULE_ENABLED!=='yes')throw Error('Scheduler disabled or unexpected trigger');
      if(!env.CINEMA_GITHUB_DISPATCH_TOKEN)throw Error('Missing dedicated dispatch credential');
      const slot=new Date(controller.scheduledTime).toISOString();
      if(!validSlot(slot,now()))throw Error('Invalid scheduled slot');
      const response=await fetcher('https://api.github.com/repos/TifloAcosta/tifloacosta-app/actions/workflows/433943308/dispatches',{
        method:'POST',redirect:'error',headers:{Authorization:'Bearer '+env.CINEMA_GITHUB_DISPATCH_TOKEN,Accept:'application/vnd.github+json','X-GitHub-Api-Version':'2026-03-10','Content-Type':'application/json'},
        body:JSON.stringify({ref:'development/next-public-1.6-500200-20261121',inputs:{mode:'scheduled',slot}}),
        signal:AbortSignal.timeout(20000)
      });
      if(![200,204].includes(response.status))throw Error('Scheduled dispatch refused: HTTP '+response.status);
      await response.body?.cancel();
      console.log(JSON.stringify({scheduledDispatch:true,status:response.status,slot}));
    }
  };
}
export default createScheduler();
