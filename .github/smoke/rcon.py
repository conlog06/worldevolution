import socket, struct, sys, time
def pkt(i, t, body):
    b = body.encode() + b"\x00\x00"
    return struct.pack("<iii", len(b) + 8, i, t) + b
def recv(s):
    n = struct.unpack("<i", s.recv(4))[0]
    data = b""
    while len(data) < n:
        data += s.recv(n - len(data))
    return data[8:-2].decode(errors="replace")
s = socket.create_connection(("127.0.0.1", 25575), timeout=60)
s.sendall(pkt(1, 3, "smoke")); recv(s)
for cmd in sys.argv[1:]:
    s.sendall(pkt(2, 2, cmd))
    print(">", cmd, "\n", recv(s))
    time.sleep(1)
