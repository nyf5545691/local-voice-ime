# -*- coding: utf-8 -*-
"""SSH 侦察:查看阿里云香港服务器上的 Nginx 配置结构。"""
import os
import paramiko
import sys

HOST = "47.238.90.26"
USER = "root"
PASSWORD = os.environ.get("IME_SSH_PASSWORD", "")

cmd = sys.argv[1] if len(sys.argv) > 1 else "echo no-cmd"

cli = paramiko.SSHClient()
cli.set_missing_host_key_policy(paramiko.AutoAddPolicy())
cli.connect(HOST, username=USER, password=PASSWORD, timeout=20)
stdin, stdout, stderr = cli.exec_command(cmd, timeout=30)
out = stdout.read().decode("utf-8", "replace")
err = stderr.read().decode("utf-8", "replace")
print(out)
if err.strip():
    print("[stderr]", err)
cli.close()
