# SOCKS5 UDP ASSOCIATE + one DNS query for 1.1.1.1:53 through the local SOCKS port (used by xray-e2e.sh).
import socket,struct,sys
s=socket.create_connection(("127.0.0.1",10808),5); s.sendall(b"\x05\x01\x00"); s.recv(2)
s.sendall(b"\x05\x03\x00\x01\x00\x00\x00\x00\x00\x00"); r=s.recv(10)
port=struct.unpack(">H",r[8:10])[0]; host=socket.inet_ntoa(r[4:8])
if host=="0.0.0.0": host="127.0.0.1"
q=b"\x12\x34\x01\x00\x00\x01\x00\x00\x00\x00\x00\x00"+b"".join(bytes([len(p)])+p.encode() for p in sys.argv[1].split("."))+b"\x00\x00\x01\x00\x01"
u=socket.socket(socket.AF_INET,socket.SOCK_DGRAM); u.settimeout(8)
u.sendto(b"\x00\x00\x00\x01"+socket.inet_aton("1.1.1.1")+struct.pack(">H",53)+q,(host,port))
d,_=u.recvfrom(4096); d=d[10:]
an=struct.unpack(">H",d[6:8])[0]; print("answers",an, "ip", ".".join(map(str,d[-4:])))
