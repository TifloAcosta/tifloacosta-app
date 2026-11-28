export const cron='0 */6 * * *';
export function validSlot(slot,now){
  if(typeof slot!=='string'||!/^\d{4}-\d{2}-\d{2}T(?:00|06|12|18):00:00\.000Z$/.test(slot))return false;
  const date=Date.parse(slot);
  return Number.isFinite(date)&&new Date(date).toISOString()===slot&&date<=now&&now-date<=3600000;
}
// Deduplicate a recently published pair before starting another expensive traversal.
export async function shouldRefresh(slot,fetcher=fetch){
  const sources=['audesc-es','audesc-latino'];
  try{
    const summaries=await Promise.all(sources.map(async source=>{
      const response=await fetcher('https://multicines.tifloacosta.com/multicines-indice/'+source+'.json',{redirect:'error',headers:{Accept:'application/json','Cache-Control':'no-cache'},signal:AbortSignal.timeout(60000)});
      if(!response.ok||response.headers.get('x-cinema-index-fallback')!=='no')throw Error('Unavailable current index');
      const version=response.headers.get('x-cinema-index-version');
      if(!/^[a-f0-9]{32}$/.test(version??''))throw Error('Invalid version');
      const index=await response.json();
      const date=Date.parse(index.generatedAt);
      if(index.schema!==1||index.complete!==true||index.sourceID!==source||!Array.isArray(index.hits)||!index.hits.length||!Number.isFinite(date)||date>Date.now())throw Error('Invalid index');
      return {version,date};
    }));
    // A recent manual run or duplicate dispatch should not regenerate the same pair.
    return summaries[0].version!==summaries[1].version||summaries.some(x=>x.date<slot-3600000);
  }catch{return true;}
}
