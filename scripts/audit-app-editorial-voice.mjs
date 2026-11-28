// Read-only editorial audit of static native app copy. Never inspects user data,
// remote articles, media titles, configuration values or credentials.
import {readdir,readFile} from 'node:fs/promises';
import {resolve,relative} from 'node:path';
const repo=resolve(import.meta.dirname,'..');
const roots=['ios-app-native/Sources','ios-app-native/ShareExtension'];
const words={
 es:/(?:^|[^\p{L}])(?:nosotros|nosotras|nuestro(?:s|a|as)?|nos|hemos|estamos|somos|tenemos|queremos|podemos|debemos|sabemos|agradecemos|trabajamos|seguimos|intentamos|recomendamos|ofrecemos|esperamos|vamos|consideramos|creemos|hacemos|dejamos|enviamos|preparamos|añadimos|incorporamos|mejoramos|presentamos|comprobamos|ponemos|preferimos|permitimos|necesitamos|solicitamos|proponemos|pedimos|recibimos|utilizamos|empleamos|aplicamos|damos|mostramos|encontramos|logramos|contamos|recordamos|avisamos|informamos|indicamos|compartimos|hemos|prevemos|haremos|estaremos|seremos|tendremos|podremos|seguiremos|pondremos|incorporaremos|recomendaremos|queríamos|estábamos|habíamos|éramos|teníamos)(?=$|[^\p{L}])/iu,
 en:/\b(?:we(?:['’](?:re|ve|ll|d))?|our(?:s)?|ourselves|us)\b/iu,
 pt:/(?:^|[^\p{L}])(?:nós|nosso[s]?|nossa[s]?|nos|estamos|temos|somos|agradecemos|podemos|queremos|oferecemos|esperamos|recomendamos|trabalhamos|vamos|fazemos|enviamos|iremos|teremos)(?=$|[^\p{L}])/iu,
 fr:/(?:^|[^\p{L}])(?:nous|notre|nos)(?=$|[^\p{L}])/iu,
 it:/(?:^|[^\p{L}])(?:noi|nostr[oaie]|siamo|abbiamo|possiamo|vogliamo|ringraziamo|offriamo|speriamo|facciamo|stiamo|andiamo|consigliamo|lavoriamo)(?=$|[^\p{L}])/iu,
 de:/(?:^|[^\p{L}])(?:wir|unser(?:e|en|em|er|es)?|uns)(?=$|[^\p{L}])/iu
};
// Additional Spanish conjugations for human review, not an automatic rewrite.
const possibleVerb=/(?:^|[^\p{L}])[\p{L}]{4,}(?:amos|emos|imos|ábamos|íamos|aremos|eremos|iremos)(?=$|[^\p{L}])/iu;
const literary=[
 'No es un manual ni unas memorias al uso. Es, sencillamente, mi manera de mirar algunas de las cosas que nos pasan a todos.',
 'Una colección de textos sobre la infancia, la ceguera, la memoria, la amistad, la dignidad, los miedos, la vida sencilla y esas pequeñas cosas que a veces entendemos mejor cuando dejamos de correr.'
];
async function walk(dir){
 const found=[];
 for(const item of await readdir(dir,{withFileTypes:true})){
  const path=resolve(dir,item.name);
  if(item.isDirectory()) found.push(...await walk(path));
  else if(item.isFile() && /\.(swift|strings|stringsdict|xcstrings)$/.test(item.name)) found.push(path);
 }
 return found;
}
const groups=new Map(),ignored=new Set();
let files=0,strings=0;
function add(text,lang,path,line,key=text){
 strings++;
 const clean=text.replace(/\\[nrt]/g,' ').replace(/\s+/g,' ').trim();
 if(clean.length<8 || /^https?:\/\/|^com\.|^tiflo\.|^org\./i.test(clean))return;
 if(!words[lang]?.test(clean) && !(lang==='es'&&possibleVerb.test(clean)))return;
 if(literary.includes(key)){ignored.add(key);return;}
 if(lang==='en' && /\bUS\b/.test(clean) && !words.en.test(clean.replace(/\bUS\b/g,'')))return;
 const group=lang+'\0'+clean;
 if(!groups.has(group))groups.set(group,{language:lang,text:clean.slice(0,350),locations:[]});
 const g=groups.get(group);
 if(g.locations.length<8)g.locations.push(relative(repo,path)+':'+line);
}
for(const root of roots){
 for(const path of await walk(resolve(repo,root))){
  files++;
  const raw=await readFile(path,'utf8');
  if(path.endsWith('.strings')){
   const lang=path.match(/([a-z]{2})\.lproj\//)?.[1]??'es';
   for(const match of raw.matchAll(/"((?:\\.|[^"\\])*)"\s*=\s*"((?:\\.|[^"\\])*)"\s*;/g)){
    const line=raw.slice(0,match.index).split('\n').length;
    add(match[1],'es',path,line,match[1]);
    add(match[2],lang,path,line,match[1]);
   }
  }else if(path.endsWith('.swift')){
   for(const match of raw.matchAll(/"""([\s\S]*?)"""|"((?:\\.|[^"\\\n])*)"/g)){
    const literal=match[1]??match[2];
    const line=raw.slice(0,match.index).split('\n').length;
    add(literal,'es',path,line);
    if(!words.es.test(literal)) add(literal,'en',path,line);
   }
  }else{
   // Other localization containers: enumerate static quoted strings for review.
   const lang=path.match(/([a-z]{2})\.lproj\//)?.[1]??'es';
   for(const match of raw.matchAll(/"((?:\\.|[^"\\])*)"/g)) add(match[1],lang,path,raw.slice(0,match.index).split('\n').length);
  }
 }
}
const candidates=[...groups.values()].sort((a,b)=>a.language.localeCompare(b.language)||a.text.localeCompare(b.text));
console.log(JSON.stringify({files,stringsExamined:strings,candidates:candidates.length,excludedLiteraryQuotes:ignored.size}));
for(const c of candidates) console.log('EDITORIAL_CANDIDATE '+JSON.stringify(c));
