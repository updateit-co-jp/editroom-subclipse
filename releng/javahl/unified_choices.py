"""Use one local p2 update URL to check core-only and then the platform add-on."""
from contextlib import contextmanager
from functools import partial
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import PurePosixPath
from threading import Thread
from zipfile import ZipFile

CORE = "jp.updateit.subclipse.feature.group"
HOST = "jp.updateit.subclipse.javahl"


class QuietHandler(SimpleHTTPRequestHandler):
    def log_message(self, *_):
        pass


@contextmanager
def local_site(archive, path):
    with ZipFile(archive) as site:
        for entry in site.infolist():
            name = PurePosixPath(entry.filename)
            if (name.is_absolute() or ".." in name.parts or "\\" in entry.filename
                    or ":" in entry.filename or (entry.external_attr >> 16) & 0o170000 == 0o120000):
                raise RuntimeError(f"invalid p2 ZIP member {entry.filename}")
        site.extractall(path)
    with ThreadingHTTPServer(("127.0.0.1", 0), partial(QuietHandler, directory=path)) as server:
        thread = Thread(target=server.serve_forever, daemon=True)
        thread.start()
        try:
            yield f"http://127.0.0.1:{server.server_port}/"
        finally:
            server.shutdown()
            thread.join()


def check_installed(runner, eclipse, fragments):
    actual = {line.partition(",")[0]
              for line in runner.bundle_cfg(eclipse).read_text(encoding="utf-8").splitlines()
              if line.startswith(HOST + ".") or line.startswith(HOST + ",")}
    if actual != fragments:
        raise RuntimeError(f"expected JavaHL components {sorted(fragments)}; got {sorted(actual)}")


def install(runner, eclipse):
    with local_site(runner.args.site, runner.root / "site-http") as uri:
        runner.director("unified-core-only", eclipse, "-repository", uri, "-installIU", CORE)
        runner.installed_root("unified-core-list", eclipse, CORE)
        check_installed(runner, eclipse, set())
        runner.director("unified-add-optional", eclipse, "-repository", uri, "-installIU", runner.args.feature)
        runner.installed_root("unified-option-list", eclipse, runner.args.feature)
        check_installed(runner, eclipse, {HOST, runner.fragment_name})
    print(f"PASS same p2 URL: core only, then only optional {runner.fragment_name}", flush=True)
