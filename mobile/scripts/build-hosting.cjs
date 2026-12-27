const fs=require('node:fs');
const path=require('node:path');
const crypto=require('node:crypto');
const {spawnSync}=require('node:child_process');
const {publicApi}=require('./hosting-config.cjs');
const root=path.resolve(__dirname,'..');
process.chdir(root);
const api=publicApi(process.env.EXPO_PUBLIC_API_URL);
const env={};
for(const key of ['PATH','HOME','TMPDIR','TEMP','TMP','LANG','LC_ALL','NODE_EXTRA_CA_CERTS',
  'HTTP_PROXY','HTTPS_PROXY','NO_PROXY','http_proxy','https_proxy','no_proxy','SystemRoot'])
  if(process.env[key])env[key]=process.env[key];
Object.assign(env,{CI:'1',EXPO_NO_DOTENV:'1',EXPO_NO_TELEMETRY:'1',
  EXPO_PUBLIC_API_URL:api,EXPO_PUBLIC_LESSON:'11',EXPO_PUBLIC_HOSTED:'true',NODE_ENV:'production'});
const expo=require.resolve('expo/bin/cli');
const result=spawnSync(process.execPath,[expo,'export','--platform','web','--output-dir','dist'],{env,stdio:'inherit'});
if(result.status!==0)process.exit(result.status || 1);
const dist=path.join(root,'dist');
function files(directory) {
  return fs.readdirSync(directory,{withFileTypes:true}).flatMap(entry=>{
    const file=path.join(directory,entry.name);
    return entry.isDirectory()?files(file):[file];
  });
}
const assets=files(dist).map(file=>'/'+path.relative(dist,file).split(path.sep).join('/'));
const version=crypto.createHash('sha256').update(fs.readFileSync(path.join(dist,'index.html'))).digest('hex').slice(0,16);
const worker=fs.readFileSync(path.join(root,'../offline-worker.js'),'utf8')
  .replace('__VERSION__',version).replace('__ASSETS__',JSON.stringify(assets.filter(file=>file!=='/offline-worker.js')));
fs.writeFileSync(path.join(dist,'offline-worker.js'),worker);
if(!fs.readFileSync(path.join(dist,'index.html'),'utf8').includes('<html'))throw Error('Missing web entry point.');
console.log('Static hosting artifact ready in mobile/dist.');
