import {spawn} from 'node:child_process';
const p=spawn('google-chrome',['--headless=new','--no-sandbox','--no-proxy-server','--remote-debugging-port=9333','--user-data-dir=/tmp/capprof','--disable-quic','about:blank'],{stdio:'ignore'});
let v;for(let i=0;i<60&&!v;i++){await new Promise(r=>setTimeout(r,200));try{v=await(await fetch('http://127.0.0.1:9333/json/version')).json()}catch{}}
const ws=new WebSocket(v.webSocketDebuggerUrl);await new Promise(r=>ws.onopen=r);let id=0,events=0;const w=new Map();
ws.onmessage=m=>{const d=JSON.parse(m.data);if(d.id){w.get(d.id)?.(d)}else if(d.method.startsWith('Network'))events++};
const call=(method,params={},sessionId)=>new Promise(r=>{const i=++id;w.set(i,r);ws.send(JSON.stringify({id:i,method,params,sessionId}))});
const t=(await call('Target.getTargets')).result.targetInfos.find(t=>t.type==='page');
const s=(await call('Target.attachToTarget',{targetId:t.targetId,flatten:true})).result.sessionId;
await call('Page.enable',{},s);await call('Page.navigate',{url:'http://localhost:8099/codec.html'},s);await new Promise(r=>setTimeout(r,1000));
const time=async()=>{const r=await call('Runtime.evaluate',{expression:`(async()=>{const a=performance.now();const b=await(await fetch('/big.bin?'+Math.random())).arrayBuffer();return Math.round(b.byteLength/1e6/((performance.now()-a)/1000)*100)/100+' MB/s'})()`,awaitPromise:true,returnByValue:true},s);return r.result.result.value};
console.log('before',await time());
console.log('enable',JSON.stringify((await call('Network.enable',{maxTotalBufferSize:0,maxResourceBufferSize:0},s)).error||'ok'));
const c=await call('Network.emulateNetworkConditions',{offline:false,latency:0,downloadThroughput:1500000,uploadThroughput:400000},s);console.log('answer',JSON.stringify(c.error||'ok'));
console.log('limited',await time());
await call('Page.navigate',{url:'http://localhost:8099/index.html'},s);await new Promise(r=>setTimeout(r,1500));
events=0;const vt=await call('Runtime.evaluate',{expression:`(async()=>{const v=document.createElement('video');v.muted=true;v.src='/v1.mp4?'+Math.random();const a=performance.now();await new Promise(r=>{v.oncanplay=r;v.onerror=r;v.load()});return Math.round(performance.now()-a)+' ms for a video to be ready, error '+(v.error&&v.error.message)})()`,awaitPromise:true,returnByValue:true},s);console.log(vt.result.result.value);
console.log('limited after a page change',await time(),'network events',events);
p.kill();process.exit(0);
