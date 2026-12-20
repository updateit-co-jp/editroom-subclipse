# Copyright (c) 2026 udi-subclipse contributors.
# SPDX-License-Identifier: EPL-1.0
"""A temporary loopback-only Apache/DAV fixture for the Windows and macOS Eclipse p2 probes."""

from contextlib import contextmanager
import os
from pathlib import Path
import re
import secrets
import socket
import ssl
import subprocess
import time
from urllib.error import HTTPError, URLError
from urllib.parse import quote
from urllib.request import HTTPSHandler, ProxyHandler, build_opener


def macports_dav_module(prefix, contents):
    """Subversion's libexecdir is not necessarily httpd's LIBEXECDIR."""
    names = {"mod_dav_svn.so", "mod_dav_svn.dylib", "mod_dav_svn.bundle"}
    matches = [Path(line.strip()) for line in contents.splitlines()
               if Path(line.strip()).name in names]
    if len(matches) != 1 or not matches[0].is_absolute():
        raise RuntimeError(f"Expected one mod_dav_svn in the installed Subversion port: {matches}")
    module = matches[0].resolve(strict=True)
    if not module.is_file() or not module.is_relative_to(prefix.resolve(strict=True)):
        raise RuntimeError(f"DAV module outside MacPorts prefix: {module}")
    return module


@contextmanager
def server(prefix, root, *, macports=False):
    """Temporary server-side tools only. They are not passed to the Eclipse process."""
    root.mkdir(mode=0o700)
    prefix = prefix.resolve(strict=True)
    programs = prefix / "bin"
    executable_suffix = "" if macports else ".exe"
    httpd = prefix / ("sbin/httpd" if macports else "usr/sbin/httpd.exe")
    env = {**os.environ, "PATH": str(programs) + os.pathsep + os.environ["PATH"]}
    env["HOME"] = str(root)
    env.pop("OPENSSL_CONF", None)

    def tool(name):
        return programs / (name + executable_suffix)

    def run(program, *args, data=None):
        return subprocess.run([str(program), *map(str, args)], cwd=root, env=env,
                              input=data, text=True, stdout=subprocess.PIPE, stderr=subprocess.PIPE,
                              timeout=40, check=True).stdout.strip()

    def posix(path):
        value = str(path.resolve()) if macports else run(tool("cygpath"), "-au", path)
        if not re.fullmatch(r"/[A-Za-z0-9_./ -]+", value):
            raise RuntimeError(f"Unsupported fixture path: {path}")
        return value

    print(run(httpd, "-v"), flush=True)
    print("Fixture server SVN:", run(tool("svn"), "--version", "--quiet"), flush=True)
    cfgroot = posix(root)
    repo = root / "repo"
    seed = root / "seed"
    seed.mkdir()
    # The probe uses the same bytes as its FSFS operation testcase.
    (seed / "file with space.txt").write_bytes(b"repository original\n")
    run(tool("svnadmin"), "create", posix(repo))
    run(tool("svn"), "--non-interactive", "import", posix(seed),
        "file://" + quote(posix(repo)), "-m", "fixture initial revision")
    passwd = secrets.token_urlsafe(24)
    # Read the fixture-only password on stdin; never put it on a CLI or in a log.
    credential = run(tool("htpasswd"), "-ni", "fixture", data=passwd + "\n")
    if not credential.startswith("fixture:"):
        raise RuntimeError("Could not build the disposable htpasswd file")
    (root / "users").write_text(credential + "\n", encoding="ascii")
    openssl = tool("openssl")
    run(openssl, "req", "-x509", "-newkey", "rsa:2048", "-nodes", "-days", "1",
        "-subj", "/CN=Subclipse disposable DAV fixture", "-addext", "basicConstraints=critical,CA:TRUE",
        "-addext", "keyUsage=critical,keyCertSign,cRLSign", "-addext", "subjectKeyIdentifier=hash",
        "-keyout", "ca.key", "-out", "ca.crt")
    run(openssl, "req", "-new", "-newkey", "rsa:2048", "-nodes", "-subj", "/CN=127.0.0.1",
        "-keyout", "server.key", "-out", "server.csr")
    (root / "tls.ext").write_text(
        "basicConstraints=critical,CA:FALSE\n"
        "keyUsage=critical,digitalSignature,keyEncipherment\n"
        "subjectKeyIdentifier=hash\nauthorityKeyIdentifier=keyid,issuer\n"
        "subjectAltName=IP:127.0.0.1\nextendedKeyUsage=serverAuth\n", encoding="ascii")
    run(openssl, "x509", "-req", "-days", "1", "-CA", "ca.crt", "-CAkey", "ca.key",
        "-set_serial", "2", "-extfile", "tls.ext", "-in", "server.csr", "-out", "server.crt")

    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        port = listener.getsockname()[1]
    url = f"https://127.0.0.1:{port}/svn"
    (root / "htdocs").mkdir()
    if macports:
        # MacPorts builds some modules into the server; loading the same one again fails.
        module_dir = Path(run(tool("apxs"), "-q", "LIBEXECDIR")).resolve(strict=True)
        if not module_dir.is_relative_to(prefix):
            raise RuntimeError(f"Apache modules outside the server's prefix: {module_dir}")
        static = {s.strip() for s in run(httpd, "-l").splitlines()}
        mpm = [] if static & {"prefork.c", "event.c", "worker.c", "mod_mpm_prefork.c",
                              "mod_mpm_event.c", "mod_mpm_worker.c"} else ["mpm_prefork"]
        modules = [*mpm, "unixd", "authn_core", "authn_file", "authz_core", "authz_user",
                   "auth_basic", "log_config", "ssl", "dav", "dav_svn"]
        dav_module = macports_dav_module(prefix, run(tool("port"), "-q", "contents", "subversion"))
        print("Registered server-side DAV module:", dav_module, flush=True)
        run("/usr/bin/lipo", dav_module, "-verify_arch", os.uname().machine)

        def module_path(name):
            path = dav_module if name == "dav_svn" else module_dir / f"mod_{name}.so"
            return posix(path.resolve(strict=True))

        loader = "\n".join(f'LoadModule {name}_module "{module_path(name)}"'
                           for name in modules if "mod_" + name + ".c" not in static)
    else:
        modules = ("mpm_worker", "unixd", "authn_core", "authn_file", "authz_core", "authz_user",
                   "auth_basic", "log_config", "ssl", "dav", "dav_svn")
        loader = "\n".join(f'LoadModule {name}_module "/usr/lib/httpd/modules/mod_{name}.so"'
                           for name in modules)
    config = root / "httpd.conf"
    config.write_text(f'''ServerRoot "{cfgroot}"
DocumentRoot "{cfgroot}/htdocs"
PidFile "{cfgroot}/httpd.pid"
Listen 127.0.0.1:{port}
ServerName 127.0.0.1
{loader}
ErrorLog "{cfgroot}/error.log"
CustomLog "{cfgroot}/access.log" "%m %>s %u %{{SSL_PROTOCOL}}x"
SSLEngine on
SSLProtocol -all +TLSv1.2
SSLSessionCache none
SSLCertificateFile "{cfgroot}/server.crt"
SSLCertificateKeyFile "{cfgroot}/server.key"
<Directory />
    Require all denied
</Directory>
<Location /svn>
    DAV svn
    SVNPath "{cfgroot}/repo"
    AuthType Basic
    AuthName "Subclipse loopback HTTPS fixture"
    AuthBasicProvider file
    AuthUserFile "{cfgroot}/users"
    Require user fixture
</Location>
''', encoding="ascii")
    # Only one test profile trusts this CA. The OS, Keychain and JDK trust stores do not change.
    for suffix in ("untrusted", "trusted"):
        conf = root / suffix
        conf.mkdir()
        settings = "[global]\nssl-trust-default-ca = no\nstore-auth-creds = no\nstore-passwords = no\n"
        if suffix == "trusted":
            settings += f"ssl-authority-files = {(root / 'ca.crt').as_posix()}\n"
        (conf / "servers").write_text(settings, encoding="utf-8")
    (root / "url.txt").write_text(url, encoding="ascii")
    (root / "password.txt").write_text(passwd, encoding="ascii")
    startup = root / "startup.log"
    context = ssl.create_default_context(cafile=str(root / "ca.crt"))
    probe = build_opener(ProxyHandler({}), HTTPSHandler(context=context))
    with startup.open("wb") as log:
        child = subprocess.Popen([str(httpd), "-X", "-f", posix(config)], cwd=root, env=env,
                                 stdout=log, stderr=subprocess.STDOUT)
        try:
            failure = None
            for _ in range(100):
                if child.poll() is not None:
                    raise RuntimeError("Local DAV server exited")
                try:
                    with probe.open(url, timeout=1) as response:
                        raise RuntimeError(f"Local DAV served an anonymous request: {response.status}")
                except HTTPError as result:
                    if result.code == 401:
                        break
                    raise
                except (URLError, TimeoutError) as exc:
                    failure = exc
                    time.sleep(0.1)
            else:
                raise RuntimeError(f"Local DAV server never challenged anonymous access: {failure}")
            print("Loopback DAV requires authentication (anonymous TLS request returned 401)", flush=True)
            yield
            accesses = (root / "access.log").read_text(encoding="ascii").splitlines()
            if (not any(re.fullmatch(r"MERGE 20[01] fixture TLSv1\.2", r) for r in accesses)
                    or not any(re.fullmatch(r"REPORT 200 fixture TLSv1\.2", r) for r in accesses)):
                raise RuntimeError(f"Missing authenticated DAV commit/update over TLS: {accesses}")
            if any(p.is_file() for s in ("untrusted", "trusted") for p in (root / s / "auth").rglob("*")):
                raise RuntimeError("The Eclipse probe persisted credentials or certificate acceptance")
            print("PASS: DAV observed authenticated commit and update over TLS 1.2", flush=True)
        except Exception:
            for path in (startup, root / "error.log"):
                if path.exists():
                    print(path.read_text(encoding="utf-8", errors="replace")[-5000:], flush=True)
            raise
        finally:
            if child.poll() is None:
                child.terminate()
                child.wait(timeout=15)
            (root / "password.txt").unlink(missing_ok=True)
