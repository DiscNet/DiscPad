#!/usr/bin/env python3
"""DiscPad native Linux receiver. Python standard library + /dev/uinput."""
from __future__ import annotations

import argparse
import fcntl
import hashlib
import hmac
import os
import secrets
import socket
import struct
import subprocess
import sys
import time
from dataclasses import dataclass

PORT = 27182
MAGIC = b"DP01"
FRAME = struct.Struct("!IhhhhBB")
EV_SYN, EV_KEY, EV_ABS = 0, 1, 3
SYN_REPORT = 0
ABS_X, ABS_Y, ABS_Z, ABS_RX, ABS_RY, ABS_RZ = range(6)
ABS_HAT0X, ABS_HAT0Y = 0x10, 0x11
BUTTONS = (0x130, 0x131, 0x134, 0x133, 0x136, 0x137,
           0x13A, 0x13B, 0x13D, 0x13E, 0x13C, 0x2C0)
AXES = (ABS_X, ABS_Y, ABS_RX, ABS_RY, ABS_Z, ABS_RZ, ABS_HAT0X, ABS_HAT0Y)
AXIS_RANGES = ((-32767, 32767),) * 4 + ((0, 255),) * 2 + ((-1, 1),) * 2
INPUT_EVENT = struct.Struct("@llHHi")
INPUT_CONFIG = struct.Struct("=80sHHHHI" + "i" * 256)


@dataclass(frozen=True)
class State:
    buttons: int = 0
    lx: int = 0
    ly: int = 0
    rx: int = 0
    ry: int = 0
    lt: int = 0
    rt: int = 0

    @classmethod
    def decode(cls, frame: bytes) -> State:
        b, lx, ly, rx, ry, lt, rt = FRAME.unpack(frame)
        return cls(b & 0xffff, max(-32767, lx), max(-32767, ly),
                   max(-32767, rx), max(-32767, ry), lt, rt)

    def axes(self) -> tuple[int, ...]:
        b = self.buttons
        hat_x = int(bool(b & (1 << 15))) - int(bool(b & (1 << 14)))
        hat_y = int(bool(b & (1 << 13))) - int(bool(b & (1 << 12)))
        return self.lx, self.ly, self.rx, self.ry, self.lt, self.rt, hat_x, hat_y


NEUTRAL = State()


def changes(previous: State, current: State):
    """Translate a snapshot to changed evdev events, ending with SYN_REPORT."""
    events = []
    for bit, key in enumerate(BUTTONS):
        old = (previous.buttons >> bit) & 1
        new = (current.buttons >> bit) & 1
        if old != new:
            events.append((EV_KEY, key, new))
    for key, old, new in zip(AXES, previous.axes(), current.axes()):
        if old != new:
            events.append((EV_ABS, key, new))
    if events:
        events.append((EV_SYN, SYN_REPORT, 0))
    return events


def _io(number: int) -> int:
    return (ord("U") << 8) | number


def _iow_int(number: int) -> int:
    # Linux generic ioctl encoding used by x86_64, aarch64 and other common PCs.
    return (1 << 30) | (4 << 16) | _io(number)


class VirtualPad:
    def __init__(self, path="/dev/uinput"):
        self.fd = os.open(path, os.O_WRONLY | os.O_CLOEXEC)
        self.previous = NEUTRAL
        self.created = False
        try:
            for event in (EV_KEY, EV_ABS):
                fcntl.ioctl(self.fd, _iow_int(100), event)  # UI_SET_EVBIT
            for key in BUTTONS:
                fcntl.ioctl(self.fd, _iow_int(101), key)  # UI_SET_KEYBIT
            minimum, maximum, fuzz, flat = ([0] * 64 for _ in range(4))
            for axis, (lo, hi) in zip(AXES, AXIS_RANGES):
                fcntl.ioctl(self.fd, _iow_int(103), axis)  # UI_SET_ABSBIT
                minimum[axis], maximum[axis] = lo, hi
            config = INPUT_CONFIG.pack(
                b"DiscPad Virtual Gamepad", 0x06, 0, 0, 1, 0,
                *maximum, *minimum, *fuzz, *flat)
            if os.write(self.fd, config) != len(config):
                raise OSError("Falha ao configurar dispositivo virtual")
            fcntl.ioctl(self.fd, _io(1))  # UI_DEV_CREATE
            self.created = True
        except BaseException:
            os.close(self.fd)
            raise

    def apply(self, state: State):
        data = b"".join(INPUT_EVENT.pack(0, 0, ev, code, value)
                        for ev, code, value in changes(self.previous, state))
        if data:
            # All events are sent in one write, including synchronization.
            if os.write(self.fd, data) != len(data):
                raise OSError("Escrita incompleta no dispositivo virtual")
        self.previous = state

    def close(self):
        try:
            if self.created:
                try:
                    self.apply(NEUTRAL)
                finally:
                    fcntl.ioctl(self.fd, _io(2))  # UI_DEV_DESTROY
        finally:
            os.close(self.fd)


class DryPad:
    def __init__(self):
        self.previous = NEUTRAL

    def apply(self, state: State):
        if state != self.previous:
            print(state, flush=True)
            self.previous = state

    def close(self):
        self.apply(NEUTRAL)


def receive_exact(sock: socket.socket, size: int, timeout: float) -> bytes:
    deadline = time.monotonic() + timeout
    data = bytearray()
    while len(data) < size:
        remaining = deadline - time.monotonic()
        if remaining <= 0:
            raise TimeoutError("Tempo limite do pacote excedido")
        sock.settimeout(remaining)
        block = sock.recv(size - len(data))
        if not block:
            raise EOFError("Conexão encerrada")
        data.extend(block)
    return bytes(data)


def handle_client(sock: socket.socket, key: str, pad, log=print,
                  idle_timeout: float = 0.75) -> bool:
    """One authenticated session; always neutralizes even on partial frames."""
    accepted = False
    try:
        sock.setsockopt(socket.IPPROTO_TCP, socket.TCP_NODELAY, 1)
        sock.settimeout(3)
        challenge = MAGIC + secrets.token_bytes(16)
        sock.sendall(challenge)
        response = receive_exact(sock, 32, 3)
        expected = hmac.digest(key.encode("ascii"), challenge, hashlib.sha256)
        if not hmac.compare_digest(response, expected):
            sock.sendall(b"\x00")
            log("Pareamento recusado: código inválido.")
            return False
        accepted = True
        sock.sendall(b"\x01")
        log("Celular conectado.")
        count = 0
        while True:
            frame = receive_exact(sock, FRAME.size, idle_timeout)
            pad.apply(State.decode(frame))
            count += 1
            if count == 30:
                sock.sendall(b"\x02")
                count = 0
    except (EOFError, TimeoutError, ConnectionError, BrokenPipeError) as exc:
        log(f"Sessão encerrada: {exc}")
    finally:
        if accepted:
            pad.apply(NEUTRAL)
    return accepted


def local_addresses() -> list[str]:
    try:
        text = subprocess.check_output(["ip", "-4", "-o", "addr", "show", "scope", "global"],
                                       text=True, stderr=subprocess.DEVNULL)
        return [f"{line.split()[1]}: {line.split()[3].split('/')[0]}"
                for line in text.splitlines() if len(line.split()) >= 4]
    except (OSError, subprocess.SubprocessError):
        return []


def main():
    parser = argparse.ArgumentParser(description="DiscPad — gamepad virtual para Linux")
    parser.add_argument("--bind", default="0.0.0.0", help="IP local de escuta (IPv4)")
    parser.add_argument("--port", type=int, default=PORT, help="Porta TCP (padrão 27182)")
    parser.add_argument("--dry-run", action="store_true", help="Testar sem /dev/uinput")
    args = parser.parse_args()
    if not 1 <= args.port <= 65535:
        parser.error("porta inválida")
    try:
        pad = DryPad() if args.dry_run else VirtualPad()
    except OSError as exc:
        print(f"Não foi possível abrir /dev/uinput: {exc}\n"
              "No CachyOS, execute sudo bash linux/install.sh e entre novamente na sessão.",
              file=sys.stderr)
        return 1
    key = secrets.token_hex(8)
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as server:
            server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            server.bind((args.bind, args.port))
            server.listen(2)
            print("\nDiscPad — receptor Linux" + (" (teste)" if args.dry_run else ""))
            print(f"Porta: {args.port}\nCódigo de pareamento: {key}")
            print("Endereços disponíveis:")
            for addr in local_addresses():
                print(f"  {addr}")
            if args.bind != "0.0.0.0":
                print(f"Escutando apenas: {args.bind}")
            print("Aguardando o celular. Ctrl+C para encerrar.\n", flush=True)
            while True:
                client, address = server.accept()
                with client:
                    print(f"Conexão de {address[0]}", flush=True)
                    try:
                        success = handle_client(client, key, pad,
                                                log=lambda msg: print(msg, flush=True))
                    except OSError as exc:
                        # Unexpected backend errors must not be silently ignored.
                        print(f"Erro: {exc}", file=sys.stderr)
                        return 1
                if not success:
                    time.sleep(0.25)
    except KeyboardInterrupt:
        print("\nDiscPad encerrado.")
    except OSError as exc:
        print(f"Erro no receptor: {exc}", file=sys.stderr)
        return 1
    finally:
        pad.close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
