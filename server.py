#!/usr/bin/env python3
"""Verkkokäyttöliittymä liekkipolttimolle. Avaa puhelimen selaimella http://<koneen-ip>:8080"""
import argparse
import json
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

from flame import Flame, add_common_args, connect

PAGE = """<!doctype html>
<html lang="fi"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>Liekki</title>
<style>
body{font-family:sans-serif;background:#111;color:#eee;margin:0;padding:24px;max-width:480px;margin:auto}
h1{color:#ff8c1a}
button{width:100%;padding:28px;font-size:1.6em;border:0;border-radius:16px;background:#ff6a00;color:#fff;margin:16px 0}
button.on{background:#444}
label{display:block;margin-top:20px}
input[type=range]{width:100%;height:40px}
</style></head><body>
<h1>🔥 Liekki</h1>
<button id="t"></button>
<label>Nopeus <span id="sv"></span><input id="speed" type="range" min="0.3" max="3" step="0.1"></label>
<label>Min. kirkkaus <span id="mv"></span>%<input id="min" type="range" min="1" max="100"></label>
<label>Max. kirkkaus <span id="xv"></span>%<input id="max" type="range" min="1" max="100"></label>
<script>
const $=id=>document.getElementById(id);
let s={};
async function post(d){const r=await fetch('/api',{method:'POST',body:JSON.stringify(d)});s=await r.json();draw();}
function draw(){
 $('t').textContent=s.running?'Sammuta':'Sytytä';$('t').className=s.running?'on':'';
 $('speed').value=s.speed;$('sv').textContent=s.speed;
 $('min').value=s.min_bright;$('mv').textContent=s.min_bright;
 $('max').value=s.max_bright;$('xv').textContent=s.max_bright;
}
$('t').onclick=()=>post({running:!s.running});
$('speed').onchange=e=>post({speed:+e.target.value});
$('min').onchange=e=>post({min_bright:+e.target.value});
$('max').onchange=e=>post({max_bright:+e.target.value});
fetch('/api').then(r=>r.json()).then(j=>{s=j;draw();});
</script></body></html>"""


def make_handler(flame):
    def state():
        return {
            "running": flame.running,
            "speed": flame.speed,
            "min_bright": flame.min_bright,
            "max_bright": flame.max_bright,
        }

    class Handler(BaseHTTPRequestHandler):
        def _send(self, body, ctype):
            data = body.encode()
            self.send_response(200)
            self.send_header("Content-Type", ctype)
            self.send_header("Content-Length", str(len(data)))
            self.end_headers()
            self.wfile.write(data)

        def do_GET(self):
            if self.path == "/api":
                self._send(json.dumps(state()), "application/json")
            else:
                self._send(PAGE, "text/html; charset=utf-8")

        def do_POST(self):
            length = int(self.headers.get("Content-Length", 0))
            try:
                req = json.loads(self.rfile.read(length) or b"{}")
            except ValueError:
                req = {}
            if "speed" in req:
                flame.speed = float(req["speed"])
            if "min_bright" in req:
                flame.min_bright = int(req["min_bright"])
            if "max_bright" in req:
                flame.max_bright = int(req["max_bright"])
            if req.get("running") is True:
                flame.start()
            elif req.get("running") is False:
                flame.stop()
            self._send(json.dumps(state()), "application/json")

        def log_message(self, *a):
            pass

    return Handler


def main():
    p = argparse.ArgumentParser(description=__doc__)
    add_common_args(p)
    p.add_argument("--port", type=int, default=8080)
    args = p.parse_args()
    flame = Flame(connect(args), args.min_bright, args.max_bright, args.speed)
    server = ThreadingHTTPServer(("0.0.0.0", args.port), make_handler(flame))
    print(f"Avaa puhelimella: http://<tämän-koneen-ip>:{args.port}")
    try:
        server.serve_forever()
    except KeyboardInterrupt:
        pass
    finally:
        flame.stop()


if __name__ == "__main__":
    main()
