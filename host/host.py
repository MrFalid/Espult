import asyncio
import secrets
import socket
import sys
import time
from pathlib import Path

from aiohttp import web
import mss
from PIL import Image
from pynput import keyboard, mouse

ROOT = Path(__file__).parent
PIN = secrets.token_urlsafe(9)
m = mouse.Controller()
k = keyboard.Controller()
clients = set()

HTML = r"""<!doctype html>
<html lang="ru"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,maximum-scale=1,user-scalable=no">
<title>Espult Remote</title><style>
*{box-sizing:border-box}body{margin:0;background:#10151d;color:#eef2f7;font:15px system-ui;display:flex;flex-direction:column;height:100dvh}
header{padding:10px 14px;background:#1a2431;display:flex;gap:10px;align-items:center}#state{color:#8bd5a6}#screen{flex:1;min-height:0;display:grid;place-items:center;background:#05080c;overflow:hidden}
canvas{max-width:100%;max-height:100%;width:100%;height:100%;object-fit:contain;touch-action:none}
.controls{padding:10px;display:grid;grid-template-columns:1fr 1fr;gap:8px;background:#18212c}
button,input{font:inherit;border:0;border-radius:10px;padding:13px;background:#2c3b4d;color:white}button:active{background:#46617d}
#keyboard{grid-column:1/-1;width:100%}.hint{font-size:11px;color:#aab7c5;padding:0 10px 8px;background:#18212c}
</style></head><body>
<header><b>ESPULT REMOTE</b><span id="state">Подключение…</span><button id="fs">⛶</button></header>
<div id="screen"><canvas id="c"></canvas></div>
<div class="controls"><button id="left">ЛЕВАЯ КНОПКА</button><button id="right">ПРАВАЯ КНОПКА</button><button id="scrollup">ПРОКРУТКА ↑</button><button id="scrolldown">ПРОКРУТКА ↓</button><input id="keyboard" placeholder="Нажмите здесь и вводите текст с клавиатуры" autocomplete="off"></div>
<div class="hint">Перетаскивание по экрану — движение мыши. Кнопки можно удерживать. Поле ниже — ввод клавиатуры.</div>
<script>
const ws=new WebSocket((location.protocol==='https:'?'wss://':'ws://')+location.host+'/ws?pin='+encodeURIComponent(new URLSearchParams(location.search).get('pin')||''));ws.binaryType='blob';
const c=document.getElementById('c'),ctx=c.getContext('2d'),state=document.getElementById('state');let img=new Image(),down=false,last=null;
ws.onopen=()=>state.textContent='Подключено';ws.onclose=()=>state.textContent='Отключено';ws.onerror=()=>state.textContent='Ошибка связи';
ws.onmessage=e=>{let u=URL.createObjectURL(e.data);img.onload=()=>{if(c.width!==img.width||c.height!==img.height){c.width=img.width;c.height=img.height}ctx.drawImage(img,0,0);URL.revokeObjectURL(u)};img.src=u};
function send(o){if(ws.readyState===1)ws.send(JSON.stringify(o))}
function pos(e){let r=c.getBoundingClientRect();return{x:Math.round((e.clientX-r.left)*c.width/r.width),y:Math.round((e.clientY-r.top)*c.height/r.height)}}
c.onpointerdown=e=>{e.preventDefault();c.setPointerCapture(e.pointerId);down=true;last=pos(e);send({type:'move',...last})};
c.onpointermove=e=>{if(!down)return;e.preventDefault();let p=pos(e);send({type:'move',...p});last=p};
c.onpointerup=c.onpointercancel=()=>{down=false;last=null};
function hold(id,button){let el=document.getElementById(id);el.onpointerdown=e=>{e.preventDefault();send({type:'button',button,down:true})};el.onpointerup=el.onpointercancel=()=>send({type:'button',button,down:false})}
hold('left','left');hold('right','right');
function wheel(d){send({type:'scroll',delta:d})}
document.getElementById('scrollup').onclick=()=>wheel(4);document.getElementById('scrolldown').onclick=()=>wheel(-4);
const input=document.getElementById('keyboard');input.addEventListener('keydown',e=>{e.preventDefault();send({type:'key',key:e.key,code:e.code,down:true});if(e.key.length===1)input.value='';});
input.addEventListener('keyup',e=>{e.preventDefault();send({type:'key',key:e.key,code:e.code,down:false})});
document.getElementById('fs').onclick=()=>document.documentElement.requestFullscreen?.();
</script></body></html>"""

def local_ip():
    s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    try:
        s.connect(("8.8.8.8", 80))
        return s.getsockname()[0]
    except OSError:
        return "127.0.0.1"
    finally:
        s.close()

async def index(request):
    return web.Response(text=HTML, content_type="text/html")

async def stream(request):
    if request.query.get("pin") != PIN:
        raise web.HTTPForbidden(text="Invalid pairing PIN")
    ws = web.WebSocketResponse(max_msg_size=1024 * 1024)
    await ws.prepare(request)
    clients.add(ws)
    try:
        with mss.mss() as sct:
            monitor = sct.monitors[1]
            last_frame = 0.0
            async for msg in ws:
                if msg.type == web.WSMsgType.TEXT:
                    try:
                        data = __import__("json").loads(msg.data)
                        typ = data.get("type")
                        if typ == "move":
                            x = int(data["x"]); y = int(data["y"])
                            m.position = (monitor["left"] + x, monitor["top"] + y)
                        elif typ == "button":
                            b = mouse.Button.left if data.get("button") == "left" else mouse.Button.right
                            (m.press if data.get("down") else m.release)(b)
                        elif typ == "scroll":
                            m.scroll(0, max(-12, min(12, int(data.get("delta", 0)))))
                        elif typ == "key":
                            key = data.get("key", "")
                            special = {"Enter": keyboard.Key.enter, "Backspace": keyboard.Key.backspace,
                                "Tab": keyboard.Key.tab, "Escape": keyboard.Key.esc, " ": keyboard.Key.space,
                                "ArrowUp": keyboard.Key.up, "ArrowDown": keyboard.Key.down,
                                "ArrowLeft": keyboard.Key.left, "ArrowRight": keyboard.Key.right,
                                "Shift": keyboard.Key.shift, "Control": keyboard.Key.ctrl,
                                "Alt": keyboard.Key.alt}
                            obj = special.get(key, key if len(key) == 1 else None)
                            if obj is not None:
                                (k.press if data.get("down") else k.release)(obj)
                    except Exception as ex:
                        print("Input error:", ex)
                elif msg.type in (web.WSMsgType.ERROR, web.WSMsgType.CLOSE):
                    break
                now = time.monotonic()
                if now - last_frame >= 1 / 15:
                    shot = sct.grab(monitor)
                    image = Image.frombytes("RGB", shot.size, shot.rgb)
                    image.thumbnail((1600, 1000))
                    import io
                    out = io.BytesIO()
                    image.save(out, format="JPEG", quality=65, optimize=True)
                    await ws.send_bytes(out.getvalue())
                    last_frame = now
    finally:
        clients.discard(ws)
        for b in (mouse.Button.left, mouse.Button.right):
            try: m.release(b)
            except Exception: pass
    return ws

async def main():
    app = web.Application()
    app.router.add_get("/", index)
    app.router.add_get("/ws", stream)
    runner = web.AppRunner(app)
    await runner.setup()
    site = web.TCPSite(runner, "0.0.0.0", 8765)
    await site.start()
    ip = local_ip()
    print("\nESPULT REMOTE HOST — Windows 10")
    print("Откройте на телефоне приложение и введите адрес:")
    print(f"http://{ip}:8765/?pin={PIN}")
    print("PIN:", PIN)
    print("Оба устройства должны быть в одной Wi-Fi сети.")
    print("Для остановки нажмите Ctrl+C.\n")
    await asyncio.Event().wait()

if __name__ == "__main__":
    try: asyncio.run(main())
    except KeyboardInterrupt: pass
