# -*- coding: utf-8 -*-
"""上传签名版 release APK 到香港服务器下载站(/var/www/download/apk/yifuIME.apk)。"""
import os
import time
import paramiko

HOST = "47.238.90.26"
USER = "root"
PASSWORD = os.environ["IME_SSH_PASSWORD"]

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
APK = os.path.join(
    BASE, "app/build/outputs/apk/release",
    "io.github.lewin671.localvoiceime-56200399-arm64-v8a-release.apk",
)
REMOTE = "/var/www/download/apk/yifuIME.apk"

cli = paramiko.SSHClient()
cli.set_missing_host_key_policy(paramiko.AutoAddPolicy())
cli.connect(HOST, username=USER, password=PASSWORD, timeout=20)

# 旧包备份
stdin, stdout, _ = cli.exec_command(
    "if [ -f %s ] && [ ! -f %s.bak-20260711 ]; then mv %s %s.bak-20260711; fi"
    % (REMOTE, REMOTE, REMOTE, REMOTE), timeout=30)
stdout.channel.recv_exit_status()
print("旧包已重命名为 yifuIME.apk.bak-20260711")

size = os.path.getsize(APK)
print(f"开始上传 {size} bytes ...")
t0 = time.time()
sftp = cli.open_sftp()

last_pct = -5
def cb(sent, total):
    global last_pct
    pct = sent * 100 // total
    if pct >= last_pct + 5:
        last_pct = pct
        rate = sent / max(time.time() - t0, 1) / 1024
        print(f"  {pct}% ({sent/1048576:.0f} MB, {rate:.0f} KB/s)", flush=True)

sftp.put(APK, REMOTE, callback=cb)
sftp.close()

stdin, stdout, _ = cli.exec_command(f"ls -la {REMOTE}", timeout=30)
print(stdout.read().decode())
cli.close()
print(f"上传完成,耗时 {(time.time()-t0)/60:.1f} 分钟")
