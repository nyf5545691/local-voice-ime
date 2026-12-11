# -*- coding: utf-8 -*-
"""部署 ime.newyifu.com:上传官网文件 + 配置 Nginx server block。"""
import os
import paramiko

HOST = "47.238.90.26"
USER = "root"
PASSWORD = os.environ.get("IME_SSH_PASSWORD", "")

BASE = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
WEBSITE = os.path.join(BASE, "website")

NGINX_CONF = """server {
    listen 80;
    server_name ime.newyifu.com;
    root /var/www/ime;
    index index.html;

    location / {
        try_files $uri $uri/ =404;
    }
}
"""

cli = paramiko.SSHClient()
cli.set_missing_host_key_policy(paramiko.AutoAddPolicy())
cli.connect(HOST, username=USER, password=PASSWORD, timeout=20)

def run(desc, cmd):
    stdin, stdout, stderr = cli.exec_command(cmd, timeout=60)
    rc = stdout.channel.recv_exit_status()
    out = stdout.read().decode("utf-8", "replace")
    err = stderr.read().decode("utf-8", "replace")
    print(f"== {desc} (rc={rc})")
    if out.strip():
        print(out)
    if err.strip():
        print("[stderr]", err)
    return rc

# 1. 站点目录
run("创建站点目录", "mkdir -p /var/www/ime")

# 2. 上传文件
sftp = cli.open_sftp()
for name in ("index.html", "logo.png"):
    local = os.path.join(WEBSITE, name)
    remote = f"/var/www/ime/{name}"
    sftp.put(local, remote)
    print(f"上传 {name} -> {remote} ({os.path.getsize(local)} bytes)")
sftp.close()

# 3. Nginx 配置
run("写入 sites-available/ime",
    "cat > /etc/nginx/sites-available/ime << 'EOF'\n" + NGINX_CONF + "EOF")
run("启用软链", "ln -sf /etc/nginx/sites-available/ime /etc/nginx/sites-enabled/ime")
rc = run("nginx 配置测试", "nginx -t")
if rc == 0:
    run("reload nginx", "systemctl reload nginx")
    run("本机验证", "curl -s -o /dev/null -w '%{http_code}' -H 'Host: ime.newyifu.com' http://127.0.0.1/")
else:
    print("!! nginx -t 失败,不 reload")

cli.close()
