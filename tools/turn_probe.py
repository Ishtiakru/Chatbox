#!/usr/bin/env python3
"""Probe STUN / TURN servers (stdlib only): STUN binding + TURN Allocate with long-term creds."""
import hashlib, hmac, os, socket, ssl, struct, sys, time, zlib

MAGIC = 0x2112A442

def attr(t, v):
    pad = (4 - len(v) % 4) % 4
    return struct.pack('>HH', t, len(v)) + v + b'\0' * pad

def msg(mtype, tid, attrs, key=None):
    body = b''.join(attrs)
    if key is not None:
        # MESSAGE-INTEGRITY over header (with length incl. MI) + attrs
        hdr = struct.pack('>HHI', mtype, len(body) + 24, MAGIC) + tid
        mi = hmac.new(key, hdr + body, hashlib.sha1).digest()
        body += attr(0x0008, mi)
    return struct.pack('>HHI', mtype, len(body), MAGIC) + tid + body

def parse(data):
    mtype, ln, _ = struct.unpack('>HHI', data[:8])
    attrs = {}
    i = 20
    while i + 4 <= 20 + ln:
        t, l = struct.unpack('>HH', data[i:i + 4])
        attrs.setdefault(t, data[i + 4:i + 4 + l])
        i += 4 + l + ((4 - l % 4) % 4)
    return mtype, attrs

def xaddr(v):
    fam, port = v[1], struct.unpack('>H', v[2:4])[0] ^ (MAGIC >> 16)
    ip = struct.unpack('>I', v[4:8])[0] ^ MAGIC
    return f"{socket.inet_ntoa(struct.pack('>I', ip))}:{port}"

class Conn:
    def __init__(self, host, port, proto):
        self.proto = proto
        if proto == 'udp':
            self.s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
            self.s.settimeout(3)
            self.addr = (socket.gethostbyname(host), port)
        else:
            raw = socket.create_connection((socket.gethostbyname(host), port), timeout=5)
            if proto == 'tls':
                ctx = ssl.create_default_context(); ctx.check_hostname = False; ctx.verify_mode = ssl.CERT_NONE
                raw = ctx.wrap_socket(raw, server_hostname=host)
            raw.settimeout(5)
            self.s = raw
    def rt(self, data):
        if self.proto == 'udp':
            for _ in range(2):
                self.s.sendto(data, self.addr)
                try:
                    return self.s.recvfrom(4096)[0]
                except socket.timeout:
                    continue
            raise TimeoutError('no reply')
        self.s.sendall(data)
        hdr = b''
        while len(hdr) < 20:
            c = self.s.recv(20 - len(hdr))
            if not c: raise ConnectionError('closed')
            hdr += c
        ln = struct.unpack('>H', hdr[2:4])[0]
        rest = b''
        while len(rest) < ln:
            c = self.s.recv(ln - len(rest))
            if not c: raise ConnectionError('closed')
            rest += c
        return hdr + rest

def stun(host, port):
    t0 = time.time()
    try:
        c = Conn(host, port, 'udp')
        tid = os.urandom(12)
        mt, a = parse(c.rt(msg(0x0001, tid, [])))
        return f"OK {xaddr(a[0x0020]) if 0x0020 in a else '?'} {int((time.time()-t0)*1000)}ms"
    except Exception as e:
        return f"FAIL {e}"

def turn(host, port, proto, user, pw):
    t0 = time.time()
    try:
        c = Conn(host, port, proto)
        transport = attr(0x0019, bytes([17, 0, 0, 0]))
        mt, a = parse(c.rt(msg(0x0003, os.urandom(12), [transport])))
        if mt == 0x0103:
            return f"OK(no-auth) {int((time.time()-t0)*1000)}ms"
        err = a.get(0x0009, b'')
        code = (err[2] * 100 + err[3]) if len(err) >= 4 else None
        if code != 401:
            return f"FAIL first-reply type={hex(mt)} code={code} {err[4:]!r}"
        realm, nonce = a[0x0014], a[0x0015]
        key = hashlib.md5(f"{user}:{realm.decode()}:{pw}".encode()).digest()
        mt, a = parse(c.rt(msg(0x0003, os.urandom(12), [transport, attr(0x0006, user.encode()), attr(0x0014, realm), attr(0x0015, nonce)], key)))
        if mt == 0x0103:
            relay = xaddr(a[0x0016]) if 0x0016 in a else '?'
            return f"OK relay={relay} {int((time.time()-t0)*1000)}ms"
        err = a.get(0x0009, b'')
        code = (err[2] * 100 + err[3]) if len(err) >= 4 else None
        return f"FAIL auth code={code} {err[4:]!r}"
    except Exception as e:
        return f"FAIL {type(e).__name__}: {e}"

if __name__ == '__main__':
    for h in ['openrelay.metered.ca', 'freestun.net', 'stun.l.google.com', 'global.relay.metered.ca', 'relay1.expressturn.com']:
        try:
            print('DNS', h, sorted({ai[4][0] for ai in socket.getaddrinfo(h, None)}))
        except Exception as e:
            print('DNS', h, 'FAIL', e)
    print('STUN google 19302 :', stun('stun.l.google.com', 19302))
    print('STUN openrelay 80 :', stun('openrelay.metered.ca', 80))
    for (h, p, pr, u, pw) in [
        ('openrelay.metered.ca', 80, 'udp', 'openrelayproject', 'openrelayproject'),
        ('openrelay.metered.ca', 443, 'udp', 'openrelayproject', 'openrelayproject'),
        ('openrelay.metered.ca', 443, 'tcp', 'openrelayproject', 'openrelayproject'),
        ('freestun.net', 3478, 'udp', 'free', 'free'),
        ('freestun.net', 3478, 'tcp', 'free', 'free'),
        ('freestun.net', 5350, 'tls', 'free', 'free'),
    ]:
        print(f'TURN {h}:{p}/{pr} :', turn(h, p, pr, u, pw))
