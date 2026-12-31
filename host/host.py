import asyncio,io,json,socket,time,ctypes,os
from aiohttp import web
import mss
from PIL import Image
from pynput import keyboard,mouse
mc=mouse.Controller(); kc=keyboard.Controller()
HTML="""<!doctype html><meta charset=utf-8><meta name=viewport content='width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no'><title>Espult Remote</title><style>body{margin:0;background:#10151d;color:white;font:15px system-ui;display:flex;flex-direction:column;height:100dvh}header,.bar{padding:10px;background:#1a2431;display:flex;gap:8px}#state{flex:1}#screen{flex:1;min-height:0;background:#05080c}canvas{width:100%;height:100%;object-fit:contain;touch-action:none}button,input{padding:13px;border:0;border-radius:9px;background:#304258;color:white;font:inherit}.bar{display:grid;grid-template-columns:1fr 1fr}input{grid-column:span 2}</style><header><b>ESPULT REMOTE</b><span id=state>Подключение</span><button onclick='document.documentElement.requestFullscreen?.()'>⛶</button></header><div id=screen><canvas id=c></canvas></div><div class=bar><button id=l>ЛЕВАЯ</button><button id=r>ПРАВАЯ</button><button onclick='send({type:"scroll",delta:4})'>ПРОКРУТКА ↑</button><button onclick='send({type:"scroll",delta:-4})'>ПРОКРУТКА ↓</button><input id=k placeholder='Нажмите для ввода с клавиатуры'></div><script>
let p=new URLSearchParams(location.search).get('pin')||'',w=new WebSocket('ws://'+location.host+'/ws?pin='+encodeURIComponent(p)),c=document.querySelector('canvas'),x=c.getContext('2d'),s=document.querySelector('#state'),held=false;w.binaryType='blob';w.onopen=()=>s.textContent='Подключено';w.onclose=()=>s.textContent='Отключено';w.onmessage=e=>{let u=URL.createObjectURL(e.data),i=new Image();i.onload=()=>{if(c.width!=i.width||c.height!=i.height){c.width=i.width;c.height=i.height}x.drawImage(i,0,0);URL.revokeObjectURL(u)};i.src=u};function send(o){if(w.readyState===1)w.send(JSON.stringify(o))}function pos(e){let b=c.getBoundingClientRect(),scale=Math.min(b.width/c.width,b.height/c.height),w=c.width*scale,h=c.height*scale,left=b.left+(b.width-w)/2,top=b.top+(b.height-h)/2;return{x:Math.round(Math.max(0,Math.min(c.width-1,(e.clientX-left)/scale))),y:Math.round(Math.max(0,Math.min(c.height-1,(e.clientY-top)/scale)))}}c.onpointerdown=e=>{e.preventDefault();c.setPointerCapture(e.pointerId);held=true;send({type:'move',...pos(e)})};c.onpointermove=e=>{if(held)send({type:'move',...pos(e)})};c.onpointerup=c.onpointercancel=()=>held=false;function hold(id,b){let a=document.getElementById(id);a.onpointerdown=e=>{e.preventDefault();send({type:'button',button:b,down:true})};a.onpointerup=a.onpointercancel=()=>send({type:'button',button:b,down:false})}hold('l','left');hold('r','right');document.querySelector('#k').onkeydown=e=>{e.preventDefault();send({type:'key',key:e.key,down:true});if(e.key.length===1)e.target.value=''};document.querySelector('#k').onkeyup=e=>{e.preventDefault();send({type:'key',key:e.key,down:false})};</script>"""
def ip():
 s=socket.socket(socket.AF_INET,socket.SOCK_DGRAM)
 try:s.connect(('1.1.1.1',53));return s.getsockname()[0]
 except:return '127.0.0.1'
 finally:s.close()
async def index(_):return web.Response(text=HTML,content_type='text/html')
def inp(d,w,h):
 t=d.get('type')
 if t=='move':mc.position=(max(0,min(w-1,int(d['x']))),max(0,min(h-1,int(d['y']))))
 elif t=='button':
  b=mouse.Button.left if d.get('button')=='left' else mouse.Button.right
  (mc.press if d.get('down') else mc.release)(b)
 elif t=='scroll':mc.scroll(0,max(-12,min(12,int(d.get('delta',0)))))
 elif t=='key':
  key=d.get('key','');sp={'Enter':keyboard.Key.enter,'Backspace':keyboard.Key.backspace,'Tab':keyboard.Key.tab,'Escape':keyboard.Key.esc,' ':' ':keyboard.Key.space,'ArrowUp':keyboard.Key.up,'ArrowDown':keyboard.Key.down,'ArrowLeft':keyboard.Key.left,'ArrowRight':keyboard.Key.right,'Shift':keyboard.Key.shift,'Control':keyboard.Key.ctrl,'Alt':keyboard.Key.alt}
  obj=sp.get(key,key if len(key)==1 else None)
  if obj is not None:(kc.press if d.get('down') else kc.release)(obj)
async def socket_handler(req):
 ws=web.WebSocketResponse();await ws.prepare(req)
 try:
  with mss.mss() as cap:
   mon=cap.monitors[1]
   async def frames():
    while not ws.closed:
     start=time.monotonic();shot=cap.grab(mon);im=Image.frombytes('RGB',shot.size,shot.rgb);buf=io.BytesIO();im.save(buf,'JPEG',quality=62);await ws.send_bytes(buf.getvalue());await asyncio.sleep(max(0,1/15-(time.monotonic()-start)))
   task=asyncio.create_task(frames())
   try:
    async for msg in ws:
     if msg.type==web.WSMsgType.TEXT:
      try:inp(json.loads(msg.data),mon['width'],mon['height'])
      except Exception as e:print('Input:',e)
   finally:
    task.cancel()
    for b in (mouse.Button.left,mouse.Button.right):
     try:mc.release(b)
     except:pass
 except Exception as e:print('Client:',e)
 return ws
async def main():
 app=web.Application();app.router.add_get('/',index);app.router.add_get('/ws',socket_handler);runner=web.AppRunner(app);await runner.setup();await web.TCPSite(runner,'0.0.0.0',8765).start()
 print('ESPULT REMOTE HOST');print('Адрес для приложения:',f'http://{ip()}:8765/');print('Устройства должны быть в одной Wi-Fi сети. Ctrl+C для выхода.')
 await asyncio.Event().wait()
if __name__=='__main__':
 # Keep Windows awake while the remote host is running (no display lock override).
 if os.name=='nt':
  try: ctypes.windll.kernel32.SetThreadExecutionState(0x80000001)  # ES_CONTINUOUS | ES_SYSTEM_REQUIRED
  except Exception: pass
 try:asyncio.run(main())
 except KeyboardInterrupt:pass
