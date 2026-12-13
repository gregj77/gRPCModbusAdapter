#!/usr/bin/env python3
"""
esp32_probe.py - bezposredni test Modbus RTU sterownika ESP32 (slave 77)
przez wskazany dongle USB-RS485, z pominieciem adaptera gRPC.

Wymaga: pyserial  (sudo apt-get install -y python3-serial)

Uzycie:
  python3 esp32_probe.py                          # wypisze dostepne porty
  python3 esp32_probe.py /dev/ttyUSB1             # pojedynczy test
  python3 esp32_probe.py --wait /dev/ttyUSB1      # kreci w kolko az dostanie poprawna odpowiedz
  python3 esp32_probe.py --scan                   # sprawdz po kolei wszystkie porty
  python3 esp32_probe.py --wait --timeout 120 /dev/ttyUSB1   # limit 120 s

Domyslnie pyta slave 77 (FC03 @21 x2). Mozna to zmienic, np. aby sprawdzic,
czy dongle na Pi w ogole odpowiada (magistrala licznikow):
  python3 esp32_probe.py --slave 1 --fc 4 --start 0 --count 2 /dev/ttyUSB0
"""
import sys
import os
import glob
import time

try:
    import serial
except ImportError:
    sys.exit("Brak pyserial. Zainstaluj:  sudo apt-get install -y python3-serial")

SLAVE = 77
FC = 0x03
START = 21
COUNT = 2
BAUD = 9600


def crc16(data):
    crc = 0xFFFF
    for b in data:
        crc ^= b
        for _ in range(8):
            crc = (crc >> 1) ^ 0xA001 if (crc & 1) else (crc >> 1)
    return bytes([crc & 0xFF, (crc >> 8) & 0xFF])


def frame(fc, start, count):
    pdu = bytes([SLAVE, fc, start >> 8, start & 0xFF, count >> 8, count & 0xFF])
    return pdu + crc16(pdu)


def crc_ok(resp):
    return len(resp) >= 4 and crc16(resp[:-2]) == resp[-2:]


def is_good_health(resp):
    return len(resp) >= 5 and resp[0] == SLAVE and resp[1] == FC and crc_ok(resp)


def list_ports():
    print("Porty /dev/ttyUSB*, /dev/ttyACM*:")
    for p in sorted(glob.glob('/dev/ttyUSB*') + glob.glob('/dev/ttyACM*')):
        print("  " + p)
    print("Stabilne nazwy /dev/serial/by-id/:")
    for b in sorted(glob.glob('/dev/serial/by-id/*')):
        print("  {}  ->  {}".format(os.path.basename(b), os.path.realpath(b)))


def open_port(port, retry=False):
    while True:
        try:
            return serial.Serial(port, BAUD, bytesize=8, parity='N', stopbits=1, timeout=0.3)
        except serial.SerialException as e:
            print("Nie moge otworzyc {}: {}".format(port, e))
            if not retry:
                return None
            print("  ... probuje ponownie za 2 s (Ctrl-C aby przerwac)")
            try:
                time.sleep(2)
            except KeyboardInterrupt:
                return None


def read_frame(ser, first_timeout=0.3, idle_timeout=0.05, max_len=32):
    ser.timeout = first_timeout
    b = ser.read(1)
    if not b:
        return b''
    buf = bytearray(b)
    ser.timeout = idle_timeout
    while len(buf) < max_len:
        b = ser.read(1)
        if not b:
            break
        buf += b
    return bytes(buf)


def exchange(ser, label, req):
    ser.reset_input_buffer()
    ser.write(req)
    ser.flush()
    resp = read_frame(ser)
    print(label)
    print("  TX: " + req.hex(' '))
    print("  RX: " + (resp.hex(' ') if resp else '<brak odpowiedzi>'))
    if not resp:
        print("  => BRAK ODPOWIEDZI")
    elif len(resp) >= 3 and (resp[1] & 0x80):
        print("  => WYJATEK Modbus 0x{:02X}".format(resp[2]))
    elif crc_ok(resp):
        print("  => OK (CRC poprawne)")
    else:
        print("  => bajty sa, ale CRC zle")
    return resp


def test_port(port):
    print("\n=== {} (slave {}, FC{} @{} x{}, {} 8N1) ===".format(port, SLAVE, FC, START, COUNT, BAUD))
    ser = open_port(port)
    if ser is None:
        return False
    with ser:
        r = exchange(ser, "  READ (FC{} @{} x{})".format(FC, START, COUNT), frame(FC, START, COUNT))
        if len(r) >= 3 and r[0] == SLAVE and r[1] == FC and crc_ok(r):
            cnt = r[2]
            regs = [int.from_bytes(r[3 + 2 * i:5 + 2 * i], 'big') for i in range(cnt // 2)]
            print("    regs[{}..{}] = {}".format(START, START + len(regs) - 1, regs))
        if FC == 0x03 and START == 21:
            exchange(ser, "  STATUS (FC04 @0 x6)", frame(0x04, 0, 6))
        return is_good_health(r)


def wait_for_response(port, interval_ms, timeout_s):
    ser = open_port(port, retry=True)
    if ser is None:
        return
    req = frame(FC, START, COUNT)
    print("== Czekam na pierwsza POPRAWNA odpowiedz (slave {}, FC{} @{} x{}) na {} ==".format(SLAVE, FC, START, COUNT, port))
    print("   Ruszaj przewodami; Ctrl-C aby przerwac.")
    t0 = time.time()
    n = 0
    try:
        with ser:
            while True:
                if timeout_s and (time.time() - t0) > timeout_s:
                    print("\n\nPrzekroczono limit {} s - brak poprawnej odpowiedzi.".format(timeout_s))
                    return
                n += 1
                ser.reset_input_buffer()
                ser.write(req)
                ser.flush()
                resp = read_frame(ser)
                if is_good_health(resp):
                    cnt = resp[2]
                    regs = [int.from_bytes(resp[3 + 2 * i:5 + 2 * i], 'big') for i in range(cnt // 2)]
                    print("\n\n*** POPRAWNA ODPOWIEDZ po {} probach ***".format(n))
                    print("  TX: " + req.hex(' '))
                    print("  RX: " + resp.hex(' '))
                    print("  regs = {}".format(regs))
                    return
                txt = resp.hex(' ') if resp else 'brak odpowiedzi'
                sys.stdout.write("\r  proba #{:<6d} RX: {:<30}".format(n, txt))
                sys.stdout.flush()
                time.sleep(interval_ms / 1000.0)
    except KeyboardInterrupt:
        print("\n\nPrzerwano (Ctrl-C).")


def main():
    global SLAVE, FC, START, COUNT
    args = sys.argv[1:]
    wait = '--wait' in args
    scan = '--scan' in args
    interval_ms = 250
    timeout_s = 0
    rest = []
    i = 0
    while i < len(args):
        a = args[i]
        if a == '--interval' and i + 1 < len(args):
            interval_ms = int(args[i + 1]); i += 2; continue
        if a == '--timeout' and i + 1 < len(args):
            timeout_s = int(args[i + 1]); i += 2; continue
        if a == '--slave' and i + 1 < len(args):
            SLAVE = int(args[i + 1]); i += 2; continue
        if a == '--fc' and i + 1 < len(args):
            FC = int(args[i + 1]); i += 2; continue
        if a == '--start' and i + 1 < len(args):
            START = int(args[i + 1]); i += 2; continue
        if a == '--count' and i + 1 < len(args):
            COUNT = int(args[i + 1]); i += 2; continue
        if a in ('--wait', '--scan'):
            i += 1; continue
        rest.append(a); i += 1

    if scan:
        hits = []
        for p in sorted(glob.glob('/dev/ttyUSB*') + glob.glob('/dev/ttyACM*')):
            if test_port(p):
                hits.append(p)
        print("\n=== Podsumowanie ===")
        print("Odpowiedzial slave {} na: {}".format(SLAVE, ", ".join(hits) if hits else "(zaden port)"))
        return

    if not rest:
        list_ports()
        print("\nPodaj port, np.:")
        print("  python3 esp32_probe.py --wait /dev/ttyUSB1")
        print("  python3 esp32_probe.py --slave 1 --fc 4 --start 0 --count 2 /dev/ttyUSB0")
        return

    port = rest[0]
    if wait:
        wait_for_response(port, interval_ms, timeout_s)
    else:
        test_port(port)


if __name__ == '__main__':
    main()