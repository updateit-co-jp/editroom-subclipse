# Copyright (c) 2026 update it, Inc. All rights reserved.
#
# This program and the accompanying materials are made available under the
# terms of the Eclipse Public License v1.0 which accompanies this distribution,
# and is available at http://www.eclipse.org/legal/epl-v10.html

"""Check core-only and the platform add-on over one isolated HTTPS p2 URL."""
from contextlib import contextmanager
from pathlib import Path, PurePosixPath
import shutil
import subprocess
import time
from zipfile import ZipFile

CORE = "jp.updateit.subclipse.feature.group"
PRODUCT = "jp.updateit.subclipse.install.feature.group"
OPTIONAL_JAVAHL = "jp.updateit.subclipse.javahl.optional.feature.group"
PRODUCT_BUNDLES = {"jp.updateit.subclipse.core", "jp.updateit.subclipse.ui",
                   "jp.updateit.subclipse.graph", "jp.updateit.subclipse.mylyn",
                   "org.eclipse.draw2d", "org.eclipse.gef",
                   "org.eclipse.mylyn.tasks.ui", "org.eclipse.mylyn.team.ui"}
HOST = "jp.updateit.subclipse.javahl"
HERE = Path(__file__).resolve().parent


@contextmanager
def local_site(runner):
    path = runner.root / "site-https"
    with ZipFile(runner.args.site) as site:
        for entry in site.infolist():
            name = PurePosixPath(entry.filename)
            if (name.is_absolute() or ".." in name.parts or "\\" in entry.filename
                    or ":" in entry.filename or (entry.external_attr >> 16) & 0o170000 == 0o120000):
                raise RuntimeError(f"invalid p2 ZIP member {entry.filename}")
        site.extractall(path)
    key = runner.tmp / "p2-key.p12"
    cert = runner.tmp / "p2-cert.cer"
    trust = runner.tmp / "p2-trust"
    # Retain the JDK trust anchors so p2 can follow the official Eclipse
    # repository reference for Graph/Mylyn without weakening TLS.
    shutil.copyfile(runner.jdk_bin.parent / "lib/security/cacerts", trust)
    port = runner.tmp / "p2-port"
    tool = str(runner.jdk_bin / "keytool")
    runner.run("p2-make-local-identity", [tool, "-genkeypair", "-alias", "p2",
               "-keyalg", "RSA", "-keysize", "2048", "-validity", "2",
               "-dname", "CN=127.0.0.1", "-ext", "SAN=ip:127.0.0.1",
               "-keystore", str(key), "-storetype", "PKCS12", "-storepass", "changeit"])
    runner.run("p2-export-local-certificate", [tool, "-exportcert", "-alias", "p2",
               "-keystore", str(key), "-storepass", "changeit", "-file", str(cert)])
    runner.run("p2-trust-local-certificate", [tool, "-importcert", "-noprompt",
               "-alias", "p2", "-file", str(cert), "-keystore", str(trust),
               "-storepass", "changeit"])
    log = runner.logs / "site-https.log"
    with log.open("wb") as out:
        server = subprocess.Popen([str(runner.jdk_bin / "java"), str(HERE / "LocalP2HttpsServer.java"),
                                   str(path), str(key), str(port)],
                                  stdout=out, stderr=subprocess.STDOUT, env=runner.env)
        try:
            for _ in range(300):
                if port.is_file() and port.read_text(encoding="ascii").isdigit():
                    break
                if server.poll() is not None:
                    raise RuntimeError(log.read_text(encoding="utf-8", errors="replace"))
                time.sleep(0.1)
            else:
                raise RuntimeError("local HTTPS p2 endpoint did not start")
            yield f"https://127.0.0.1:{int(port.read_text(encoding='ascii'))}/", trust
        finally:
            if server.poll() is None:
                server.terminate()
                try:
                    server.wait(timeout=10)
                except subprocess.TimeoutExpired:
                    server.kill()
                    server.wait()


def check_installed(runner, eclipse, fragments):
    bundles = {line.partition(",")[0]
               for line in runner.bundle_cfg(eclipse).read_text(encoding="utf-8").splitlines()}
    actual = {name for name in bundles if name == HOST or name.startswith(HOST + ".")}
    if actual != fragments:
        raise RuntimeError(f"expected JavaHL components {sorted(fragments)}; got {sorted(actual)}")
    if not PRODUCT_BUNDLES <= bundles:
        raise RuntimeError(f"product omitted mandatory bundles {sorted(PRODUCT_BUNDLES - bundles)}")


def install(runner, eclipse):
    product_only = runner.copy_installed(eclipse, runner.root / "product-only")
    with local_site(runner) as (uri, trust):
        def install_ius(label, target, *units):
            args = runner.java_args(target)
            position = args.index("-jar")
            args[position:position] = [f"-Djavax.net.ssl.trustStore={trust}",
                                       "-Djavax.net.ssl.trustStorePassword=changeit"]
            runner.run(label, args + ["-application", "org.eclipse.equinox.p2.director",
                                      "-repository", uri, "-followReferences",
                                      "-installIU", ",".join(units)], cwd=target, timeout=420)

        # No manual Eclipse repository is supplied; p2 follows the product's
        # repository reference for the official prerequisites if not installed.
        install_ius("unified-product-only", product_only, PRODUCT)
        runner.installed_root("unified-product-list", product_only, PRODUCT)
        check_installed(runner, product_only, set())
        print("PASS product includes Graph and Mylyn; JavaHL remains absent", flush=True)
        # These are the only two selectable roots. Resolve both from a fresh
        # Eclipse, matching Select All even when the environment filter is off.
        install_ius("unified-select-all", eclipse, PRODUCT, OPTIONAL_JAVAHL)
        runner.installed_root("unified-all-product-list", eclipse, PRODUCT)
        runner.installed_root("unified-all-native-list", eclipse, OPTIONAL_JAVAHL)
        check_installed(runner, eclipse, {HOST, runner.fragment_name})
    print(f"PASS same p2 URL: Select All installed product and only {runner.fragment_name}", flush=True)
