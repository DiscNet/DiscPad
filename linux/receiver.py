#!/usr/bin/env python3
"""DiscPad native Linux receiver. Python standard library + /dev/uinput."""
from __future__ import annotations

import argparse
import fcntl
import hashlib
import hmac
import os
import secrets
import shutil
import socket
import struct
import subprocess
import sys
import time
from dataclasses import dataclass

PORT = 27182
MAGIC = b"DP01"
FRAME_V1 = struct.Struct("!IhhhhBB")
FRAME = struct.Struct("!IhhhhBBhhBBB")
EV_SYN, EV_KEY, EV_REL, EV_ABS = 0, 1, 2, 3
REL_X, REL_Y = 0, 1
BTN_LEFT, BTN_RIGHT = 0x110, 0x111
BTN_TL2, BTN_TR2 = 0x138, 0x139
SYN_REPORT = 0
ABS_X, ABS_Y, ABS_Z, ABS_RX, ABS_RY, ABS_RZ = range(6)
ABS_HAT0X, ABS_HAT0Y = 0x10, 0x11
ABS_GAS, ABS_BRAKE = 0x09, 0x0A
BUTTONS = (0x130, 0x131, 0x134, 0x133, 0x136, 0x137,
           0x13A, 0x13B, 0x13D, 0x13E, 0x13C, 0x2C0)
AXES = (ABS_X, ABS_Y, ABS_RX, ABS_RY, ABS_Z, ABS_RZ, ABS_HAT0X, ABS_HAT0Y)
AXIS_RANGES = ((-32767, 32767),) * 4 + ((0, 255),) * 2 + ((-1, 1),) * 2
ANDROID_AXES = (ABS_X, ABS_Y, ABS_Z, ABS_RZ, ABS_BRAKE, ABS_GAS, ABS_HAT0X, ABS_HAT0Y)
ANDROID_TRIGGER_AXES = (ABS_BRAKE, ABS_GAS)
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
    dx: int = 0
    dy: int = 0
    mouse: int = 0
    left_taps: int = 0
    right_taps: int = 0

    @classmethod
    def decode(cls, frame: bytes) -> State:
        if len(frame) == FRAME_V1.size:
            b, lx, ly, rx, ry, lt, rt = FRAME_V1.unpack(frame)
            dx = dy = mouse = left = right = 0
        else:
            b, lx, ly, rx, ry, lt, rt, dx, dy, mouse, left, right = FRAME.unpack(frame)
        return cls(b & 0xffff, max(-32767, lx), max(-32767, ly),
                   max(-32767, rx), max(-32767, ry), lt, rt,
                   dx, dy, mouse & 3, min(left, 4), min(right, 4))

    def axes(self) -> tuple[int, ...]:
        b = self.buttons
        hat_x = int(bool(b & (1 << 15))) - int(bool(b & (1 << 14)))
        hat_y = int(bool(b & (1 << 13))) - int(bool(b & (1 << 12)))
        return self.lx, self.ly, self.rx, self.ry, self.lt, self.rt, hat_x, hat_y


NEUTRAL = State()


def changes(previous: State, current: State, analog_triggers=False, force=False, android=False):
    """Translate a snapshot to changed evdev events, ending with SYN_REPORT."""
    events = []
    for bit, key in enumerate(BUTTONS):
        old = (previous.buttons >> bit) & 1
        new = (current.buttons >> bit) & 1
        if force or old != new:
            events.append((EV_KEY, key, new))
    for key, old, new in ((BTN_TL2, previous.lt, current.lt),
                          (BTN_TR2, previous.rt, current.rt)):
        if force or bool(old) != bool(new):
            events.append((EV_KEY, key, int(bool(new))))
    axes = ANDROID_AXES if android else AXES
    triggers = ANDROID_TRIGGER_AXES if android else (ABS_Z, ABS_RZ)
    for key, old, new in zip(axes, previous.axes(), current.axes()):
        # Digital triggers by default: generic game readers may otherwise treat
        # unsigned ABS_Z as the right-stick X, giving a permanent left input.
        if key in triggers and not analog_triggers:
            continue
        if force or old != new:
            events.append((EV_ABS, key, new))
    if events:
        events.append((EV_SYN, SYN_REPORT, 0))
    return events


def _io(number: int) -> int:
    return (ord("U") << 8) | number


def _iow_int(number: int) -> int:
    # Linux generic ioctl encoding used by x86_64, aarch64 and other common PCs.
    return (1 << 30) | (4 << 16) | _io(number)


def mouse_changes(previous: int, state: State):
    events = []
    if state.dx:
        events.append((EV_REL, REL_X, state.dx))
    if state.dy:
        events.append((EV_REL, REL_Y, state.dy))
    for bit, key in enumerate((BTN_LEFT, BTN_RIGHT)):
        old, new = (previous >> bit) & 1, (state.mouse >> bit) & 1
        if old != new:
            events.append((EV_KEY, key, new))
    if events:
        events.append((EV_SYN, SYN_REPORT, 0))
    for bit, key, count in ((0, BTN_LEFT, state.left_taps), (1, BTN_RIGHT, state.right_taps)):
        if not state.mouse & (1 << bit):
            for _ in range(count):
                events.extend(((EV_KEY, key, 1), (EV_SYN, SYN_REPORT, 0),
                               (EV_KEY, key, 0), (EV_SYN, SYN_REPORT, 0)))
    return events


def send_events(fd, events):
    data = b"".join(INPUT_EVENT.pack(0, 0, ev, code, value) for ev, code, value in events)
    if data and os.write(fd, data) != len(data):
        raise OSError("Escrita incompleta no dispositivo virtual")


class VirtualMouse:
    def __init__(self, path):
        self.fd = os.open(path, os.O_WRONLY | os.O_CLOEXEC)
        self.buttons = 0
        try:
            for event in (EV_KEY, EV_REL):
                fcntl.ioctl(self.fd, _iow_int(100), event)
            for key in (BTN_LEFT, BTN_RIGHT):
                fcntl.ioctl(self.fd, _iow_int(101), key)
            for axis in (REL_X, REL_Y):
                fcntl.ioctl(self.fd, _iow_int(102), axis)
            config = INPUT_CONFIG.pack(b"DiscPad Touchpad Mouse", 0x06, 0, 0, 1, 0, *([0]*256))
            if os.write(self.fd, config) != len(config):
                raise OSError("Falha ao configurar mouse virtual")
            fcntl.ioctl(self.fd, _io(1))
        except BaseException:
            os.close(self.fd)
            raise

    def apply(self, state):
        send_events(self.fd, mouse_changes(self.buttons, state))
        self.buttons = state.mouse

    def close(self):
        try:
            try:
                self.apply(NEUTRAL)
            finally:
                fcntl.ioctl(self.fd, _io(2))
        finally:
            os.close(self.fd)


class VirtualPad:
    def __init__(self, path="/dev/uinput", analog_triggers=False, enable_mouse=True, android=False):
        self.fd = os.open(path, os.O_WRONLY | os.O_CLOEXEC)
        self.previous = NEUTRAL
        self.created = False
        self.analog_triggers = analog_triggers
        self.android = android
        self.mouse = None
        try:
            for event in (EV_KEY, EV_ABS):
                fcntl.ioctl(self.fd, _iow_int(100), event)  # UI_SET_EVBIT
            for key in (*BUTTONS, BTN_TL2, BTN_TR2):
                fcntl.ioctl(self.fd, _iow_int(101), key)  # UI_SET_KEYBIT
            minimum, maximum, fuzz, flat = ([0] * 64 for _ in range(4))
            axes = ANDROID_AXES if android else AXES
            triggers = ANDROID_TRIGGER_AXES if android else (ABS_Z, ABS_RZ)
            for axis, (lo, hi) in zip(axes, AXIS_RANGES):
                if axis in triggers and not analog_triggers:
                    continue
                fcntl.ioctl(self.fd, _iow_int(103), axis)  # UI_SET_ABSBIT
                minimum[axis], maximum[axis] = lo, hi
            config = INPUT_CONFIG.pack(
                b"DiscPad Virtual Gamepad", 0x06, 0, 0, 2, 0,
                *maximum, *minimum, *fuzz, *flat)
            if os.write(self.fd, config) != len(config):
                raise OSError("Falha ao configurar dispositivo virtual")
            fcntl.ioctl(self.fd, _io(1))  # UI_DEV_CREATE
            self.created = True
            send_events(self.fd, changes(NEUTRAL, NEUTRAL, self.analog_triggers, force=True, android=self.android))
            if enable_mouse:
                self.mouse = VirtualMouse(path)
        except BaseException:
            os.close(self.fd)
            raise

    def apply(self, state: State):
        send_events(self.fd, changes(self.previous, state, self.analog_triggers, android=self.android))
        self.previous = state
        if self.mouse is not None:
            self.mouse.apply(state)

    def close(self):
        try:
            if self.created:
                try:
                    self.apply(NEUTRAL)
                finally:
                    fcntl.ioctl(self.fd, _io(2))  # UI_DEV_DESTROY
        finally:
            os.close(self.fd)
            if self.mouse is not None:
                self.mouse.close()


class DryPad:
    def __init__(self):
        self.previous = NEUTRAL

    def apply(self, state: State):
        if state != self.previous or state.dx or state.dy or state.left_taps or state.right_taps:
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
        expected_v2 = hmac.digest(key.encode("ascii"), b"DP02" + challenge[4:], hashlib.sha256)
        v2 = hmac.compare_digest(response, expected_v2)
        if not v2 and not hmac.compare_digest(response, expected):
            sock.sendall(b"\x00")
            log("Pareamento recusado: código inválido.")
            return False
        accepted = True
        sock.sendall(b"\x01")
        log("Celular conectado (DP02)." if v2 else "Celular conectado (DP01).")
        count = 0
        while True:
            frame = receive_exact(sock, FRAME.size if v2 else FRAME_V1.size, idle_timeout)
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
    addresses = []
    try:
        text = subprocess.check_output(["ip", "-4", "-o", "addr", "show", "scope", "global"],
                                       text=True, stderr=subprocess.DEVNULL)
        addresses = [f"{line.split()[1]}: {line.split()[3].split('/')[0]}"
                for line in text.splitlines() if len(line.split()) >= 4]
    except (OSError, subprocess.SubprocessError):
        pass
    if addresses:
        return addresses
    # Android can restrict netlink/IP enumeration. A UDP connect asks the
    # kernel for the selected source address without sending a packet.
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_DGRAM) as sock:
            sock.connect(("192.0.2.1", 9))
            source = sock.getsockname()[0]
            if source != "0.0.0.0":
                addresses.append(f"rota padrão: {source}")
    except OSError:
        pass
    return addresses


class UsbLink:
    """Own only the reverse mapping created by this receiver on one USB phone."""
    def __init__(self, port, run=subprocess.run):
        self.endpoint = f"tcp:{port}"
        self.run = run
        self.serial = None
        self.owned = False
        self.last_message = None

    def adb(self, *args):
        result = self.run(["adb", "-d", *args], capture_output=True, text=True,
                          timeout=4, check=False)
        if result.returncode:
            raise RuntimeError((result.stderr or result.stdout).strip() or "ADB indisponível")
        return result.stdout.strip()

    def ensure(self):
        serial = self.adb("get-serialno")
        if not serial or serial == "unknown":
            raise RuntimeError("Nenhum celular USB autorizado")
        if self.serial is not None and self.serial != serial:
            raise RuntimeError("Conecte novamente o celular original ou reinicie o receiver")
        self.serial = serial
        for line in self.adb("reverse", "--list").splitlines():
            fields = line.split()
            if len(fields) >= 2 and fields[-2] == self.endpoint:
                if fields[-1] != self.endpoint:
                    raise RuntimeError(f"{self.endpoint} já está em uso por outro túnel; escolha outra porta")
                return
        self.adb("reverse", "--no-rebind", self.endpoint, self.endpoint)
        self.owned = True

    def poll(self):
        try:
            self.ensure()
            message = "USB pronto. Escolha USB direto no aplicativo."
        except (RuntimeError, OSError, subprocess.TimeoutExpired) as exc:
            message = f"Aguardando USB: {exc}. Autorize a depuração USB e conecte apenas um celular."
        if message != self.last_message:
            print(message, flush=True)
            self.last_message = message

    def close(self):
        if not self.owned:
            return
        try:
            if self.adb("get-serialno") == self.serial:
                for line in self.adb("reverse", "--list").splitlines():
                    if line.split()[-2:] == [self.endpoint, self.endpoint]:
                        self.adb("reverse", "--remove", self.endpoint)
                        break
        except (RuntimeError, OSError, subprocess.TimeoutExpired):
            pass


def uinput_path(explicit=None):
    if explicit:
        return explicit
    candidates = ("/dev/uinput", "/dev/input/uinput")
    for path in candidates:
        if os.access(path, os.W_OK):
            return path
    for path in candidates:
        if os.path.exists(path):
            return path
    return "/dev/uinput"


def main():
    parser = argparse.ArgumentParser(description="DiscPad — receptor Linux / Android")
    parser.add_argument("--android", action="store_true", help="Mapeamento de gamepad Android / Termux")
    parser.add_argument("--uinput", help="Caminho do dispositivo uinput já autorizado")
    parser.add_argument("--bind", default=None, help="IP local de escuta (IPv4)")
    parser.add_argument("--usb", action="store_true", help="USB direto via ADB Reverse (só loopback)")
    parser.add_argument("--port", type=int, default=PORT, help="Porta TCP (padrão 27182)")
    parser.add_argument("--dry-run", action="store_true", help="Testar sem /dev/uinput")
    parser.add_argument("--analog-triggers", action="store_true",
                        help="Expor também eixos Z/RZ de gatilho (mapeamento avançado)")
    parser.add_argument("--no-mouse", action="store_true", help="Não criar mouse virtual")
    args = parser.parse_args()
    if not 1 <= args.port <= 65535:
        parser.error("porta inválida")
    if args.usb and args.bind not in (None, "127.0.0.1"):
        parser.error("--usb aceita apenas --bind 127.0.0.1")
    if args.usb and args.android:
        parser.error("No Android, use rede local/hotspot ou Bluetooth HID; --usb usa ADB no Linux.")
    if args.usb and not shutil.which("adb"):
        parser.error("Instale android-tools (CachyOS/Arch: sudo pacman -S android-tools)")
    args.bind = args.bind or ("127.0.0.1" if args.usb else "0.0.0.0")
    usb = UsbLink(args.port) if args.usb else None
    try:
        pad = DryPad() if args.dry_run else VirtualPad(path=uinput_path(args.uinput), analog_triggers=args.analog_triggers or args.android, enable_mouse=not args.no_mouse, android=args.android)
    except OSError as exc:
        print(f"Não foi possível criar o dispositivo virtual: {exc}", file=sys.stderr)
        if args.android:
            print("O Android não disponibilizou uinput a este processo. Use o modo Bluetooth HID do app "
                  "para jogos sem uinput, ou --dry-run para testar apenas a conexão.", file=sys.stderr)
        else:
            print("No CachyOS, execute sudo bash linux/install.sh e entre novamente na sessão.", file=sys.stderr)
        return 1
    key = secrets.token_hex(8)
    try:
        with socket.socket(socket.AF_INET, socket.SOCK_STREAM) as server:
            server.setsockopt(socket.SOL_SOCKET, socket.SO_REUSEADDR, 1)
            server.bind((args.bind, args.port))
            server.listen(2)
            print("\nDiscPad — receptor " + ("Android/Termux" if args.android else "Linux") + (" (teste)" if args.dry_run else ""))
            print(f"Porta: {args.port}\nCódigo de pareamento: {key}")
            if usb:
                print("Modo USB direto — sem Wi-Fi ou internet")
                server.settimeout(2)
            else:
                print("Endereços disponíveis:")
                addresses = local_addresses()
                for addr in addresses:
                    print(f"  {addr}")
                if not addresses:
                    print("  Consulte o IP Wi-Fi nas configurações de rede do dispositivo.")
            if args.bind != "0.0.0.0":
                print(f"Escutando apenas: {args.bind}")
            print("Aguardando o celular. Ctrl+C para encerrar.\n", flush=True)
            while True:
                if usb:
                    usb.poll()
                try:
                    client, address = server.accept()
                except socket.timeout:
                    continue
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
        try:
            if usb:
                usb.close()
        finally:
            pad.close()
    return 0


if __name__ == "__main__":
    raise SystemExit(main())
