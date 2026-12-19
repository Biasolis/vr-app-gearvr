"""VRApp Monitor: transmite um monitor deste PC para o VRApp (só imagem).

Uso:  python vrapp_monitor.py [--monitor 0] [--usb]
  --usb   aceita apenas conexões pelo cabo (adb reverse), sem abrir nada na rede.

Segurança: conexão TLS; cada celular novo precisa ser aprovado nesta janela, conferindo
o código de 6 dígitos mostrado nos óculos. Só aceita endereços da rede local.
"""
import argparse
import hashlib
import ipaddress
import json
import os
import shutil
import socket
import ssl
import subprocess
import sys
import threading
from pathlib import Path

PORT, DISCOVERY_PORT = 47800, 47801
DATA = Path(os.environ.get("LOCALAPPDATA", Path.home())) / "VRApp"
CERT, KEY, ALLOWED = DATA / "cert.pem", DATA / "key.pem", DATA / "aparelhos.json"


def find_tool(name, extra):
    found = shutil.which(name)
    if found:
        return found
    for pattern_root, pattern in extra:
        matches = sorted(Path(pattern_root).glob(pattern)) if Path(pattern_root).is_dir() else []
        if matches:
            return str(matches[-1])
    sys.exit(f"{name} não encontrado")


def ensure_certificate():
    DATA.mkdir(parents=True, exist_ok=True)
    if CERT.exists() and KEY.exists():
        return
    openssl = find_tool("openssl", [(r"C:\Program Files\Git\usr\bin", "openssl.exe"),
                                    (r"C:\Program Files\Git\mingw64\bin", "openssl.exe")])
    subprocess.run([openssl, "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "3650",
                    "-subj", "/CN=vrapp-monitor", "-keyout", str(KEY), "-out", str(CERT)],
                   check=True, capture_output=True)


def fingerprint():
    der = ssl.PEM_cert_to_DER_cert(CERT.read_text())
    return hashlib.sha256(der).hexdigest()


def pairing_code(token):
    digest = hashlib.sha256((fingerprint() + token).encode()).digest()
    return f"{int.from_bytes(digest[:4], 'big') % 1_000_000:06d}"


def allowed():
    try:
        return set(json.loads(ALLOWED.read_text()))
    except (OSError, ValueError):
        return set()


# codificadores em ordem de preferência; o primeiro que funcionar é usado
ENCODERS = {
    "h264_nvenc": ["-preset", "p1", "-tune", "ull", "-zerolatency", "1", "-forced-idr", "1"],
    "h264_qsv": ["-preset", "veryfast", "-async_depth", "1", "-look_ahead", "0"],
    "libx264": ["-preset", "ultrafast", "-tune", "zerolatency"],
}


def choose_encoder(ffmpeg):
    for name, options in ENCODERS.items():
        test = subprocess.run([ffmpeg, "-hide_banner", "-loglevel", "quiet", "-f", "lavfi", "-i",
                               "color=size=1920x1080:rate=60", "-frames:v", "5", "-c:v", name, *options,
                               "-f", "null", "-"])
        if test.returncode == 0:
            return name
    sys.exit("Nenhum codificador H.264 funcionou.")


def ffmpeg_command(ffmpeg, encoder, monitor):
    pixels = "yuv420p" if encoder == "libx264" else "nv12"
    return [ffmpeg, "-hide_banner", "-loglevel", "error",
            "-f", "lavfi", "-i",
            f"ddagrab=output_idx={monitor}:framerate=60:draw_mouse=1,hwdownload,format=bgra",
            "-vf", "scale=1920:1080:force_original_aspect_ratio=decrease,"
                   f"pad=1920:1080:(ow-iw)/2:(oh-ih)/2,format={pixels}",
            "-c:v", encoder, *ENCODERS[encoder],
            "-bf", "0", "-g", "60", "-b:v", "16M", "-maxrate", "16M", "-bufsize", "1M",
            # AUD separa os quadros no celular; dump_extra repete o cabeçalho a cada quadro-chave
            "-bsf:v", "dump_extra=freq=keyframe,h264_metadata=aud=insert",
            "-flush_packets", "1", "-f", "h264", "pipe:1"]

def read_line(connection):
    data = b""
    while not data.endswith(b"\n") and len(data) < 200:
        byte = connection.recv(1)
        if not byte:
            break
        data += byte
    return data.decode("ascii", "replace").strip()


def serve(connection, address, args, ffmpeg, console):
    process = None
    try:
        connection.settimeout(20)
        parts = read_line(connection).split()
        if len(parts) != 2 or parts[0] != "HELLO" or len(parts[1]) != 64:
            return
        token = parts[1]
        key = hashlib.sha256(token.encode()).hexdigest()
        if key not in allowed():
            connection.sendall(b"PAIR\n")
            with console:
                answer = input(f"\nNovo aparelho em {address}. Código nos óculos: "
                               f"{pairing_code(token)}\nOs códigos são iguais? Autorizar? (s/n): ")
            if answer.strip().lower() != "s":
                connection.sendall(b"NO\n")
                return
            ALLOWED.write_text(json.dumps(sorted(allowed() | {key})))
        connection.settimeout(10)
        connection.sendall(b"OK 1920 1080\n")
        print(f"Transmitindo para {address}. Ctrl+C encerra.")
        process = subprocess.Popen(ffmpeg_command(ffmpeg, args.encoder, args.monitor), stdout=subprocess.PIPE)
        while True:
            chunk = process.stdout.read1(65536)
            if not chunk:
                print("O ffmpeg parou.")
                return
            connection.sendall(chunk)
    except (OSError, ssl.SSLError) as error:
        print(f"Conexão encerrada: {error.__class__.__name__}")
    finally:
        if process:
            process.kill()
        connection.close()


def discovery():
    """Responde à procura do celular na rede local."""
    udp = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    udp.bind(("0.0.0.0", DISCOVERY_PORT))
    while True:
        data, source = udp.recvfrom(64)
        if data == b"VRAPP_DISCOVER" and is_local(source[0]):
            udp.sendto(f"VRAPP_SERVER {PORT}".encode(), source)


def is_local(address):
    ip = ipaddress.ip_address(address)
    return ip.is_private or ip.is_loopback


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--monitor", type=int, default=0, help="0, 1, 2...")
    parser.add_argument("--usb", action="store_true", help="só pelo cabo (adb reverse)")
    args = parser.parse_args()

    ffmpeg = find_tool("ffmpeg", [(Path(os.environ.get("LOCALAPPDATA", "")) / "Microsoft/WinGet/Packages",
                                   "Gyan.FFmpeg*/**/bin/ffmpeg.exe")])
    ensure_certificate()
    args.encoder = choose_encoder(ffmpeg)
    print(f"Codificador: {args.encoder}")
    context = ssl.SSLContext(ssl.PROTOCOL_TLS_SERVER)
    context.minimum_version = ssl.TLSVersion.TLSv1_2
    context.load_cert_chain(CERT, KEY)

    server = socket.socket()
    server.bind(("127.0.0.1" if args.usb else "0.0.0.0", PORT))
    server.listen(2)
    server.settimeout(1)          # para o Ctrl+C funcionar no Windows
    if not args.usb:
        threading.Thread(target=discovery, daemon=True).start()
    print(f"VRApp Monitor pronto (monitor {args.monitor}). Abra 'Monitor do PC' no VRApp.")
    console = threading.Lock()
    while True:
        try:
            raw, (address, _) = server.accept()
        except socket.timeout:
            continue
        if not is_local(address):
            raw.close()
            continue
        try:
            raw.settimeout(10)
            connection = context.wrap_socket(raw, server_side=True)
        except (OSError, ssl.SSLError):
            raw.close()
            continue
        threading.Thread(target=serve, args=(connection, address, args, ffmpeg, console), daemon=True).start()


if __name__ == "__main__":
    try:
        main()
    except KeyboardInterrupt:
        pass
