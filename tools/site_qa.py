"""Run offline static checks. Add chromium firefox webkit to run Playwright."""
from html.parser import HTMLParser
from http.server import SimpleHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from threading import Thread
from urllib.parse import urlparse
import os
import sys

ROOT = Path(__file__).resolve().parents[1] / "website"
BASE = "/NEXVARY-Privacy-Mesh/"
WIDTHS = [320, 360, 390, 412, 768, 1024, 1280, 1440, 1920]


class Check(HTMLParser):
    def __init__(self, page):
        super().__init__()
        self.ids, self.targets = set(), set()
        self.page = page
        self.feed(page.read_text(encoding="utf8"))
        self.close()
        assert self.targets <= self.ids, self.targets - self.ids

    def handle_starttag(self, tag, attrs):
        attrs = dict(attrs)
        if "id" in attrs:
            assert attrs["id"] not in self.ids
            self.ids.add(attrs["id"])
        if tag == "img":
            assert "alt" in attrs
        assert "download" not in attrs
        target = attrs.get("href") or attrs.get("src")
        if attrs.get("property") == "og:image":
            target = attrs["content"]
        if not target:
            return
        assert ".apk" not in target.lower() and "/releases/download" not in target
        if target.startswith("#"):
            self.targets.add(target[1:])
            return
        url = urlparse(target)
        if url.netloc == "nexvary.github.io":
            target = url.path
        elif url.scheme or url.netloc:
            assert tag == "a"
            assert target == "mailto:info@nexvary.com" or (
                url.scheme == "https" and url.netloc in {
                    "nexvary.com", "nexvary.net", "github.com", "www.youtube.com", "www.facebook.com", "x.com"
                })
            return
        file = ROOT / target[len(BASE):] if target.startswith(BASE) else self.page.parent / target
        if file.is_dir():
            file /= "index.html"
        assert file.resolve().is_relative_to(ROOT) and file.is_file(), file


class Server(SimpleHTTPRequestHandler):
    def log_message(self, *args):
        pass

    def do_GET(self):
        if not self.path.startswith(BASE):
            return self.send_error(404)
        self.path = self.path[len(BASE)-1:]
        super().do_GET()


def run(engine, url):
    opts = {}
    if path := os.getenv(engine.name.upper() + "_PATH"):
        opts["executable_path"] = path
    browser = engine.launch(**opts)
    errors = []
    page = browser.new_page(reduced_motion="reduce")
    page.on("pageerror", lambda error: errors.append(str(error)))
    page.on("response", lambda r: errors.append(r.url) if r.status >= 400 else None)
    page.on("requestfailed", lambda r: errors.append(r.url))
    page.goto(url)
    assert page.locator("html").get_attribute("lang") == "en"
    for lang in ["ar", "en"]:
        page.locator(".lang").click()
        page.wait_for_url(f"**/{lang}/index.html")
        assert page.evaluate("document.documentElement.dir") == ("rtl" if lang == "ar" else "ltr")
        assert page.evaluate("Array.from(document.images).every(i => i.complete && i.naturalWidth)")
        for width in WIDTHS:
            page.set_viewport_size(dict(width=width, height=850))
            menu = page.locator("#menu")
            assert menu.is_visible() == (width <= 960)
            if width <= 960:
                menu.click()
                assert page.locator("nav").is_visible()
                page.keyboard.press("Escape")
                assert not page.locator("nav").is_visible()
            for theme in ["dark", "light"]:
                if page.evaluate("document.documentElement.dataset.theme") != theme:
                    page.locator("#theme").click()
                assert page.evaluate("document.documentElement.dataset.theme") == theme
                assert page.evaluate("document.documentElement.scrollWidth <= innerWidth"), (lang, width)
    if engine.name == "chromium":
        mobile = browser.new_page(**devices["Pixel 5"])
        for lang in ["ar", "en"]:
            mobile.goto(url + lang + "/")
            assert mobile.evaluate("document.documentElement.scrollWidth <= innerWidth")
    assert not errors, errors
    print(engine.name, browser.version, "36 layouts passed")
    browser.close()


if __name__ == "__main__":
    for name in ("index.html", "404.html", "en/index.html", "ar/index.html"):
        Check(ROOT / name)
    print("Static site checks passed")
    if sys.argv[1:]:
        from playwright.sync_api import sync_playwright
        os.chdir(ROOT)
        with ThreadingHTTPServer(("127.0.0.1", 0), Server) as server, sync_playwright() as pw:
            Thread(target=server.serve_forever, daemon=True).start()
            devices = pw.devices
            for name in sys.argv[1:]:
                run(getattr(pw, name), f"http://127.0.0.1:{server.server_port}{BASE}")
            server.shutdown()
