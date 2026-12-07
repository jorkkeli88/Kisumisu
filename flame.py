#!/usr/bin/env python3
"""Oranssi liekehtivä efekti Nedis/Tuya-älypolttimolle (paikallinen LAN-ohjaus)."""
import argparse
import json
import os
import random
import signal
import sys
import threading
import time

import tinytuya


def load_config(path):
    if os.path.exists(path):
        with open(path) as f:
            return json.load(f)
    return {}


def connect(args):
    cfg = load_config(args.config)
    dev_id = args.id or cfg.get("device_id")
    ip = args.ip or cfg.get("ip")
    key = args.key or cfg.get("local_key")
    version = args.version or cfg.get("version", 3.3)
    if not (dev_id and ip and key):
        sys.exit("Puuttuu device_id / ip / local_key (katso README.md)")
    d = tinytuya.BulbDevice(dev_id, ip, key)
    d.set_version(version)
    d.set_socketPersistent(True)
    return d


def add_common_args(p):
    p.add_argument("--config", default="config.json", help="JSON: device_id, ip, local_key, version")
    p.add_argument("--id")
    p.add_argument("--ip")
    p.add_argument("--key")
    p.add_argument("--version", type=float)
    p.add_argument("--min-bright", type=int, default=25, help="Minimikirkkaus %% (1-100)")
    p.add_argument("--max-bright", type=int, default=100, help="Maksimikirkkaus %% (1-100)")
    p.add_argument("--speed", type=float, default=1.0, help="Liekin nopeus (1.0 = normaali)")


class Flame:
    """Liekkiefekti, joka pyörii omassa säikeessään. Asetuksia voi muuttaa lennossa."""

    def __init__(self, dev, min_bright=25, max_bright=100, speed=1.0):
        self.dev = dev
        self.min_bright = min_bright
        self.max_bright = max_bright
        self.speed = speed
        self._stop = threading.Event()
        self._thread = None

    @property
    def running(self):
        return self._thread is not None and self._thread.is_alive()

    def start(self):
        if self.running:
            return
        self._stop.clear()
        self._thread = threading.Thread(target=self._loop, daemon=True)
        self._thread.start()

    def stop(self, restore=True):
        self._stop.set()
        if self._thread:
            self._thread.join()
        if restore:
            self.dev.set_white(1000, 600)

    def _loop(self):
        self.dev.set_mode("colour")
        bright = 0.6
        hue = 18.0
        while not self._stop.is_set():
            lo = max(0.01, self.min_bright / 100)
            hi = max(lo, self.max_bright / 100)
            # Satunnaiskävely: kirkkaus ja sävy elävät, välillä "roihahdus"
            bright += random.uniform(-0.35, 0.35)
            if random.random() < 0.08:
                bright = hi
            bright = min(hi, max(lo, bright))
            hue = min(32, max(6, hue + random.uniform(-6, 6)))
            # Kirkkaampi -> keltaisempi, himmeämpi -> punaisempi
            h = (hue + (bright - lo) / max(hi - lo, 0.01) * 6) / 360
            try:
                self.dev.set_hsv(h, 1.0, bright, nowait=True)
            except Exception as e:
                print("Virhe:", e, file=sys.stderr)
                self._stop.wait(1)
            interval = max(0.12, 0.2 / max(self.speed, 0.1))
            self._stop.wait(interval * random.uniform(0.6, 1.5))


def main():
    p = argparse.ArgumentParser(description=__doc__)
    add_common_args(p)
    args = p.parse_args()
    flame = Flame(connect(args), args.min_bright, args.max_bright, args.speed)
    flame.start()
    signal.signal(signal.SIGTERM, lambda *_: sys.exit(0))
    try:
        while True:
            time.sleep(1)
    except (KeyboardInterrupt, SystemExit):
        flame.stop()


if __name__ == "__main__":
    main()
